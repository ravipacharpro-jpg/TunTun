package codex

import (
	"encoding/base64"
	"encoding/json"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
)

const codexAccountsDirName = "tuntun-accounts"

func (m *Manager) accountsDir() string {
	return filepath.Join(m.codexHome(), codexAccountsDirName)
}

func (m *Manager) authFilePath() string {
	return filepath.Join(m.codexHome(), "auth.json")
}

func extractCodexAccountLabel(raw []byte) string {
	var m map[string]interface{}
	if json.Unmarshal(raw, &m) != nil {
		return ""
	}
	if email, _ := m["email"].(string); strings.TrimSpace(email) != "" {
		return strings.TrimSpace(email)
	}
	if tokens, _ := m["tokens"].(map[string]interface{}); tokens != nil {
		if idTok, _ := tokens["id_token"].(string); idTok != "" {
			if email := emailFromJWT(idTok); email != "" {
				return email
			}
		}
	}
	if key, _ := m["OPENAI_API_KEY"].(string); len(key) >= 8 {
		return "api-" + key[len(key)-4:]
	}
	return "default"
}

func emailFromJWT(tok string) string {
	parts := strings.Split(tok, ".")
	if len(parts) < 2 {
		return ""
	}
	payload, err := base64.RawURLEncoding.DecodeString(parts[1])
	if err != nil {
		return ""
	}
	var claims map[string]interface{}
	if json.Unmarshal(payload, &claims) != nil {
		return ""
	}
	if email, _ := claims["email"].(string); strings.TrimSpace(email) != "" {
		return strings.TrimSpace(email)
	}
	return ""
}

func sanitizeAccountName(label string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(strings.TrimSpace(label)) {
		if (r >= 'a' && r <= 'z') || (r >= '0' && r <= '9') || r == '@' || r == '.' || r == '_' || r == '-' {
			b.WriteRune(r)
		}
	}
	s := strings.Trim(b.String(), "._-")
	if s == "" {
		return "account"
	}
	return s
}

func (m *Manager) handleAccounts(w http.ResponseWriter, r *http.Request, action string) {
	dir := m.accountsDir()
	authPath := m.authFilePath()

	switch {
	case action == "" && r.Method == http.MethodGet:
		liveRaw, err := os.ReadFile(authPath)
		current := ""
		if err == nil && len(liveRaw) > 0 {
			current = extractCodexAccountLabel(liveRaw)
		}
		entries, _ := os.ReadDir(dir)
		var list []map[string]interface{}
		for _, e := range entries {
			if e.IsDir() || !strings.HasSuffix(e.Name(), ".json") {
				continue
			}
			raw, err := os.ReadFile(filepath.Join(dir, e.Name()))
			if err != nil {
				continue
			}
			label := strings.TrimSuffix(e.Name(), ".json")
			if extracted := extractCodexAccountLabel(raw); extracted != "" && extracted != "default" {
				label = extracted
			}
			list = append(list, map[string]interface{}{
				"email": label,
				"file":  strings.TrimSuffix(e.Name(), ".json"),
			})
		}
		sort.Slice(list, func(i, j int) bool {
			return list[i]["email"].(string) < list[j]["email"].(string)
		})
		writeJSON(w, http.StatusOK, map[string]interface{}{
			"success":  true,
			"current":  current,
			"accounts": list,
		})

	case action == "save" && r.Method == http.MethodPost:
		liveRaw, err := os.ReadFile(authPath)
		if err != nil || len(liveRaw) == 0 {
			writeJSON(w, http.StatusBadRequest, map[string]interface{}{"success": false, "error": "No active Codex login to save"})
			return
		}
		if err := os.MkdirAll(dir, 0o700); err != nil {
			writeJSON(w, http.StatusInternalServerError, map[string]interface{}{"success": false, "error": err.Error()})
			return
		}
		label := extractCodexAccountLabel(liveRaw)
		name := sanitizeAccountName(label) + ".json"
		if err := os.WriteFile(filepath.Join(dir, name), liveRaw, 0o600); err != nil {
			writeJSON(w, http.StatusInternalServerError, map[string]interface{}{"success": false, "error": err.Error()})
			return
		}
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "email": label})

	case action == "switch" && r.Method == http.MethodPost:
		var req struct {
			Email string `json:"email"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		target := sanitizeAccountName(req.Email)
		raw, err := os.ReadFile(filepath.Join(dir, target+".json"))
		if err != nil {
			writeJSON(w, http.StatusNotFound, map[string]interface{}{"success": false, "error": "Saved Codex account not found"})
			return
		}
		_ = os.MkdirAll(m.codexHome(), 0o700)
		if err := os.WriteFile(authPath, raw, 0o600); err != nil {
			writeJSON(w, http.StatusInternalServerError, map[string]interface{}{"success": false, "error": err.Error()})
			return
		}
		m.Stop()
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "email": extractCodexAccountLabel(raw)})

	case action == "delete" && r.Method == http.MethodPost:
		var req struct {
			Email string `json:"email"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		target := sanitizeAccountName(req.Email)
		_ = os.Remove(filepath.Join(dir, target+".json"))
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true})

	case action == "clear" && r.Method == http.MethodPost:
		_ = os.Remove(authPath)
		m.Stop()
		writeJSON(w, http.StatusOK, map[string]interface{}{"success": true})

	default:
		writeJSON(w, http.StatusMethodNotAllowed, map[string]interface{}{"success": false, "error": "unsupported accounts action"})
	}
}

func (m *Manager) handleUninstall(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		writeJSON(w, http.StatusMethodNotAllowed, map[string]interface{}{"success": false, "error": "POST only"})
		return
	}
	m.Stop()
	var removed []string
	if bin, err := m.ResolveBinary(); err == nil && bin != "" {
		if strings.HasPrefix(bin, m.HomeDir) {
			if os.Remove(bin) == nil {
				removed = append(removed, bin)
			}
		}
	}
	localBin := filepath.Join(m.HomeDir, ".local", "bin", "codex")
	if os.Remove(localBin) == nil {
		removed = append(removed, localBin)
	}
	writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "removed": removed})
}
