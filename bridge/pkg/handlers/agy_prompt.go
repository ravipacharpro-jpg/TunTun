package handlers

import (
	"bytes"
	"context"
	"encoding/json"
	"io"
	"net/http"
	"os/exec"
	"strings"
	"time"

	"gemini-server/pkg/procgroup"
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

	// Print mode is a one-shot turn; give it up to ten minutes, as the app's
	// HTTP client does. Never run through a shell: the prompt is a plain arg.
	ctx, cancel := context.WithTimeout(r.Context(), 10*time.Minute)
	defer cancel()
	cmd := exec.CommandContext(ctx, bin, agyPromptArgs(req)...)
	procgroup.HideConsole(cmd)
	cmd.Stdin = nil
	if h.Cfg.WorkspaceDir != "" {
		cmd.Dir = h.Cfg.WorkspaceDir
	}
	var stdout, stderr bytes.Buffer
	cmd.Stdout = &stdout
	cmd.Stderr = &stderr // agy logs noise to stderr before google.Init; keep it out of the reply
	if err := cmd.Run(); err != nil {
		msg := strings.TrimSpace(stderr.String())
		if msg == "" {
			msg = err.Error()
		}
		writeJSON(w, http.StatusBadGateway, map[string]interface{}{"success": false, "error": msg})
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
