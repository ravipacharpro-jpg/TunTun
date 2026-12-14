package opencode

import (
	"encoding/json"
	"io"
	"net/http"
	"os"
	"path/filepath"
)

// Free-only mode keeps the app on zero-cost lanes: OpenCode's built-in free models and the
// bundled anonymous gateways. It is on by default in this free-focused build; a user who adds a
// paid key can turn it off through /api/opencode/free-only.
type freeOnlySetting struct {
	Enabled bool `json:"enabled"`
}

func (m *Manager) freeOnlyPath() string { return filepath.Join(m.dataDir(), "free_only.json") }

func (m *Manager) freeOnlyEnabled() bool {
	data, err := os.ReadFile(m.freeOnlyPath())
	if err != nil {
		return true
	}
	var s freeOnlySetting
	if json.Unmarshal(data, &s) != nil {
		return true
	}
	return s.Enabled
}

func (m *Manager) handleFreeOnly(w http.ResponseWriter, r *http.Request) {
	if r.Method == http.MethodPut {
		var s freeOnlySetting
		if err := json.NewDecoder(io.LimitReader(r.Body, 1<<12)).Decode(&s); err != nil {
			writeJSON(w, http.StatusOK, map[string]interface{}{"success": false, "error": "invalid JSON"})
			return
		}
		if err := writePrivate(m.freeOnlyPath(), s); err != nil {
			writeJSON(w, http.StatusOK, map[string]interface{}{"success": false, "error": err.Error()})
			return
		}
		if err := m.writeConfig(); err != nil {
			writeJSON(w, http.StatusOK, map[string]interface{}{"success": false, "error": err.Error()})
			return
		}
		m.reloadQuietly(r.Context())
	}
	writeJSON(w, http.StatusOK, map[string]interface{}{"success": true, "enabled": m.freeOnlyEnabled()})
}
