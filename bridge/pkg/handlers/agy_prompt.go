package handlers

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"strings"
	"time"

	"gemini-server/pkg/androiddns"
	"gemini-server/pkg/procgroup"
	"gemini-server/pkg/security"
)

// A single Antigravity prompt, run through `agy --print` and returned as text.
// The old adapter only checked the CLI/account/hub and then returned a canned
// status line; the user's prompt never reached agy. This endpoint is the real
// prompt path for the app's Antigravity chat agent.
//
//	POST /api/agy/prompt {"prompt", "model"?, "effort"?, "mode"?, "conversation"?}
//	     -> {"success": true, "output": "...", "conversation": "..."}
//	     -> {"success": false, "error": "..."}
type agyPromptRequest struct {
	Prompt       string `json:"prompt"`
	Model        string `json:"model"`
	Effort       string `json:"effort"`
	Mode         string `json:"mode"`
	Conversation string `json:"conversation"`
}

func agyPromptArgs(req agyPromptRequest) []string {
	args := []string{"--print", req.Prompt, "--output-format", "text"}
	if req.Model != "" {
		args = append(args, "--model", req.Model)
	}
	if req.Effort != "" {
		args = append(args, "--effort", req.Effort)
	}
	if req.Mode != "" {
		args = append(args, "--mode", req.Mode)
	}
	if req.Conversation != "" {
		args = append(args, "--conversation", req.Conversation)
	}
	return args
}

const agySignInHint = "Antigravity CLI is not signed in on this device. Open Settings → AI Agents → Google Antigravity → Sign in with Google, then try again."

// cleanAgyPromptError keeps the app's chat clean: agy logs a glog line before google.Init,
// prints a long OAuth URL, and waits on interactive auth. None of that belongs in a reply.
func cleanAgyPromptError(stderr, fallback string) string {
	lower := strings.ToLower(stderr)
	if strings.Contains(lower, "authentication required") ||
		strings.Contains(lower, "authentication failed") ||
		strings.Contains(lower, "authentication timed out") {
		return agySignInHint
	}
	var lines []string
	for _, line := range strings.Split(stderr, "\n") {
		l := strings.TrimSpace(line)
		if l == "" || strings.HasPrefix(l, "ERROR: logging before") ||
			strings.HasPrefix(l, "warning:") || strings.HasPrefix(l, "https://accounts.google.com/") ||
			strings.HasPrefix(l, "Or, paste the") || strings.HasPrefix(l, "Waiting for authentication") {
			continue
		}
		lines = append(lines, l)
	}
	msg := strings.Join(lines, "\n")
	if msg == "" {
		msg = fallback
	}
	if len(msg) > 600 {
		msg = msg[:600] + "…"
	}
	return msg
}

// AgyPromptHandler answers POST /api/agy/prompt.
func (h *Handler) AgyPromptHandler(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeJSON(w, http.StatusMethodNotAllowed, map[string]interface{}{"success": false, "error": "POST only"})
		return
	}
	var req agyPromptRequest
	if err := json.NewDecoder(io.LimitReader(r.Body, 1<<20)).Decode(&req); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]interface{}{"success": false, "error": "invalid JSON: " + err.Error()})
		return
	}
	req.Prompt = strings.TrimSpace(req.Prompt)
	if req.Prompt == "" || len(req.Prompt) > 100000 {
		writeJSON(w, http.StatusBadRequest, map[string]interface{}{"success": false, "error": "prompt needed (max 100000 chars)"})
		return
	}

	bin := h.agyPath()
	if bin == "" || !agyInstalled(bin) {
		writeJSON(w, http.StatusServiceUnavailable, map[string]interface{}{"success": false, "error": "agy CLI not installed"})
		return
	}

	// A missing/stale token makes `agy --print` open an interactive OAuth flow and wait
	// 60s, then dumps a long URL into chat. Check the same token file the accounts
	// endpoint uses and fail fast with an actionable message instead.
	token, tokenErr := readAgyTokenFile(h.agyLiveTokenPath())
	if tokenErr != nil || (agyTokenIdentity(token) == "" && agyTokenEmail(token) == "") {
		writeJSON(w, http.StatusUnauthorized, map[string]interface{}{"success": false, "error": agySignInHint})
		return
	}

	if h.HubManager != nil && h.HubManager.IsRunning() {
		reply, hubCID, err := h.runPromptViaHub(r.Context(), req)
		if err == nil && strings.TrimSpace(reply) != "" {
			writeJSON(w, http.StatusOK, map[string]interface{}{
				"success":      true,
				"output":       strings.TrimSpace(reply),
				"conversation": hubCID,
			})
			return
		}
		// Only fail fast on explicit auth/CSRF errors; for execution/cascade errors,
		// fall through to `agy --print` which handles model & agent routing natively.
		if err != nil {
			low := strings.ToLower(err.Error())
			if strings.Contains(low, "unauthenticated") || strings.Contains(low, "csrf") {
				writeJSON(w, http.StatusBadGateway, map[string]interface{}{
					"success": false,
					"error":   "AGY Hub: " + err.Error(),
				})
				return
			}
		}
	}

	// Print mode is a one-shot turn; give it up to ten minutes, as the app's
	// HTTP client does. Never run through a shell: the prompt is a plain arg.
	ctx, cancel := context.WithTimeout(r.Context(), 10*time.Minute)
	defer cancel()
	cmd := exec.CommandContext(ctx, bin, agyPromptArgs(req)...)
	procgroup.HideConsole(cmd)
	cmd.Stdin = nil
	if h.Cfg != nil && h.Cfg.HomeDir != "" {
		env := append(os.Environ(),
			"HOME="+h.Cfg.HomeDir,
			"USERPROFILE="+h.Cfg.HomeDir,
			"AGY_NO_UPDATE_PROMPT=1",
			"CI=1",
		)
		if pAddr := androiddns.LocalDNSProxyAddr(); pAddr != "" {
			env = append(env,
				"HTTP_PROXY="+pAddr,
				"HTTPS_PROXY="+pAddr,
				"http_proxy="+pAddr,
				"https_proxy="+pAddr,
				"NO_PROXY=127.0.0.1,localhost",
			)
		}
		cmd.Env = env
	}
	if h.Cfg.WorkspaceDir != "" {
		cmd.Dir = h.Cfg.WorkspaceDir
	}
	var stdout, stderr bytes.Buffer
	cmd.Stdout = &stdout
	cmd.Stderr = &stderr // agy logs noise to stderr before google.Init; keep it out of the reply
	if err := cmd.Run(); err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]interface{}{
			"success": false,
			"error":   cleanAgyPromptError(stderr.String(), err.Error()),
		})
		return
	}
	output := strings.TrimSpace(stdout.String())
	if output == "" {
		writeJSON(w, http.StatusBadGateway, map[string]interface{}{"success": false, "error": "agy returned empty output"})
		return
	}
	writeJSON(w, http.StatusOK, map[string]interface{}{
		"success":      true,
		"output":       output,
		"conversation": req.Conversation,
	})
}

func (h *Handler) runPromptViaHub(ctx context.Context, req agyPromptRequest) (string, string, error) {
	csrf := h.HubManager.CurrentCsrf()
	if csrf == "" {
		csrf = h.HubManager.FetchCsrfToken()
	}
	if csrf == "" {
		csrf = "true"
	}
	header := security.DefaultHeader
	if strings.TrimSpace(h.SecToken) != "" && !h.HubManager.NoPatch {
		header = security.BuildFramedHeader(h.SecToken)
	}
	baseURL := fmt.Sprintf("http://127.0.0.1:%s/exa.language_server_pb.LanguageServerService", h.HubManager.HubPort)
	client := &http.Client{Timeout: 30 * time.Second}

	callHub := func(method string, payload interface{}) (map[string]interface{}, error) {
		raw, _ := json.Marshal(payload)
		httpReq, err := http.NewRequestWithContext(ctx, http.MethodPost, baseURL+"/"+method, bytes.NewReader(raw))
		if err != nil {
			return nil, err
		}
		httpReq.Header.Set("Content-Type", "application/json")
		httpReq.Header.Set("Connect-Protocol-Version", "1")
		httpReq.Header.Set(header, csrf)
		resp, err := client.Do(httpReq)
		if err != nil {
			return nil, err
		}
		defer resp.Body.Close()
		body, _ := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
		if resp.StatusCode < 200 || resp.StatusCode >= 300 {
			return nil, fmt.Errorf("%s HTTP %d: %s", method, resp.StatusCode, strings.TrimSpace(string(body)))
		}
		var out map[string]interface{}
		if err := json.Unmarshal(body, &out); err != nil {
			return nil, err
		}
		return out, nil
	}

	cid := strings.TrimSpace(req.Conversation)
	if cid == "" {
		startBody := map[string]interface{}{
			"source": "CORTEX_TRAJECTORY_SOURCE_CASCADE_CLIENT",
		}
		if h.Cfg != nil && h.Cfg.WorkspaceDir != "" {
			uri := "file://" + h.Cfg.WorkspaceDir
			startBody["workspaceUris"] = []string{uri}
			startBody["overrideWorkspaceUris"] = []string{uri}
		}
		res, err := callHub("StartCascade", startBody)
		if err != nil {
			return "", "", err
		}
		cid, _ = res["cascadeId"].(string)
		if cid == "" {
			return "", "", fmt.Errorf("StartCascade returned no cascadeId")
		}
	}

	plannerCfg := map[string]interface{}{
		"toolConfig": map[string]interface{}{
			"runCommand": map[string]interface{}{
				"autoCommandConfig": map[string]interface{}{
					"autoExecutionPolicy": "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER",
				},
			},
		},
	}
	if strings.TrimSpace(req.Model) != "" {
		plannerCfg["requestedModel"] = map[string]interface{}{"model": strings.TrimSpace(req.Model)}
	}
	sendBody := map[string]interface{}{
		"cascadeId": cid,
		"items":     []map[string]interface{}{{"text": req.Prompt}},
		"cascadeConfig": map[string]interface{}{
			"plannerConfig":  plannerCfg,
			"executorConfig": map[string]interface{}{"useCoreDirect": true},
		},
		"customAgentSpec": map[string]interface{}{
			"builtinAgent": map[string]interface{}{
				"defaultAgent": map[string]interface{}{
					"isGoogle":      false,
					"isInteractive": true,
				},
			},
		},
	}
	if _, err := callHub("SendUserCascadeMessage", sendBody); err != nil {
		return "", cid, err
	}

	startTime := time.Now()
	deadline := startTime.Add(3 * time.Minute)
	sawRunning := false
	consecErrors := 0
	var lastErr error
	for time.Now().Before(deadline) {
		if ctx.Err() != nil {
			return "", cid, ctx.Err()
		}
		time.Sleep(500 * time.Millisecond)
		trajRes, err := callHub("GetCascadeTrajectory", map[string]interface{}{"cascadeId": cid})
		if err != nil {
			lastErr = err
			consecErrors++
			if consecErrors >= 10 {
				return "", cid, lastErr
			}
			continue
		}
		consecErrors = 0
		traj, _ := trajRes["trajectory"].(map[string]interface{})
		status, _ := trajRes["status"].(string)
		if status == "" && traj != nil {
			status, _ = traj["status"].(string)
		}
		if status == "CASCADE_RUN_STATUS_RUNNING" || status == "CASCADE_RUN_STATUS_WAITING_FOR_USER" {
			sawRunning = true
			continue
		}
		var steps []interface{}
		if traj != nil {
			steps, _ = traj["steps"].([]interface{})
		}
		if len(steps) == 0 {
			if stepsRes, sErr := callHub("GetCascadeTrajectorySteps", map[string]interface{}{"cascadeId": cid, "stepOffset": 0}); sErr == nil {
				steps, _ = stepsRes["steps"].([]interface{})
			}
		}
		for i := len(steps) - 1; i >= 0; i-- {
			st, _ := steps[i].(map[string]interface{})
			if st == nil {
				continue
			}
			if pr, _ := st["plannerResponse"].(map[string]interface{}); pr != nil {
				for _, k := range []string{"modifiedResponse", "response", "text"} {
					if txt, _ := pr[k].(string); strings.TrimSpace(txt) != "" {
						return txt, cid, nil
					}
				}
				if items, _ := pr["responseItems"].([]interface{}); len(items) > 0 {
					var sb strings.Builder
					for _, it := range items {
						if m, _ := it.(map[string]interface{}); m != nil {
							if t, _ := m["text"].(string); strings.TrimSpace(t) != "" {
								sb.WriteString(t)
							}
						}
					}
					if strings.TrimSpace(sb.String()) != "" {
						return strings.TrimSpace(sb.String()), cid, nil
					}
				}
			}
			if em, _ := st["errorMessage"].(map[string]interface{}); em != nil {
				if errObj, _ := em["error"].(map[string]interface{}); errObj != nil {
					for _, k := range []string{"userErrorMessage", "shortError", "fullError", "message"} {
						if msg, _ := errObj[k].(string); strings.TrimSpace(msg) != "" {
							return "", cid, fmt.Errorf("%s", msg)
						}
					}
				}
				if msg, _ := em["message"].(string); strings.TrimSpace(msg) != "" {
					return "", cid, fmt.Errorf("%s", msg)
				}
			}
			if errObj, _ := st["error"].(map[string]interface{}); errObj != nil {
				if msg, _ := errObj["message"].(string); strings.TrimSpace(msg) != "" {
					return "", cid, fmt.Errorf("%s", msg)
				}
			}
		}
		if status != "" && status != "CASCADE_RUN_STATUS_IDLE" {
			return "", cid, fmt.Errorf("cascade ended with status %s", status)
		}
		if (sawRunning || time.Since(startTime) > 15*time.Second) && status == "CASCADE_RUN_STATUS_IDLE" && len(steps) > 0 {
			lastRaw, _ := json.Marshal(steps[len(steps)-1])
			s := string(lastRaw)
			if len(s) > 400 {
				s = s[:400]
			}
			return "", cid, fmt.Errorf("cascade idle after %d steps: %s", len(steps), s)
		}
	}
	if lastErr != nil {
		return "", cid, lastErr
	}
	return "", cid, fmt.Errorf("timed out waiting for AGY Hub response")
}
