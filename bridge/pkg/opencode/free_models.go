package opencode

import (
	"context"
	"encoding/json"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"
)

// kiloModelsURL is the live catalog of the bundled keyless gateway. A variable so tests can
// point it at a local server.
var kiloModelsURL = "https://api.kilo.ai/api/gateway/models"

// freeCacheTTL: a cached free-model list is reused for a day; after that the next start
// refreshes it in the background. The bundled list below is the offline fallback.
const freeCacheTTL = 24 * time.Hour

type freeModelCache struct {
	FetchedAt time.Time     `json:"fetched_at"`
	Models    []CustomModel `json:"models"`
}

// kiloFreeModels is the offline fallback used before the first successful refresh, and when
// the gateway is unreachable. The live catalog replaces it once refreshFreeModels succeeds.
func kiloFreeModels() []CustomModel {
	return []CustomModel{
		{ID: "kilo-auto/free", Name: "Kilo Auto Free"},
		{ID: "openrouter/free", Name: "OpenRouter Free Router (via Kilo)"},
		{ID: "reflection/beam-contributor", Name: "Beam 1.0 Contributor (free)"},
		{ID: "stealth/glyph-cluster", Name: "Glyph Cluster (free)"},
		{ID: "nvidia/nemotron-3.5-lightning:free", Name: "Nemotron 3.5 Lightning (free)"},
		{ID: "nvidia/nemotron-3.5-super-vl:free", Name: "Nemotron 3.5 Super VL (free)"},
		{ID: "nvidia/nemotron-3-ultra-550b-a55b:free", Name: "Nemotron 3 Ultra (free)"},
		{ID: "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning:free", Name: "Nemotron 3 Nano Omni (free)"},
		{ID: "meta/muse-ember-1.1:free", Name: "Muse Ember 1.1 (free)"},
		{ID: "upstage/solar-mini-4-5-free", Name: "Solar Mini 4.5 (free)"},
		{ID: "recursive/flint-v1.1:free", Name: "Flint 1.1 (free)"},
		{ID: "z-ai/glm-5.3:free", Name: "GLM 5.3 (free)"},
		{ID: "scaledown/toolcall:free", Name: "ScaleDown Toolcall (free)"},
		{ID: "google/gemma-4-31b-it:free", Name: "Gemma 4 31B (free)"},
		{ID: "liquid/lfm-3-1.7b:free", Name: "LFM3 1.7B (free)"},
	}
}

func (m *Manager) freeModelsPath() string { return filepath.Join(m.dataDir(), "free_models.json") }

// loadFreeModels returns the cached live list while it is fresh, else the bundled fallback.
// Called with provMu held by writeConfig, so it deliberately takes no lock of its own.
func (m *Manager) loadFreeModels() []CustomModel {
	data, err := os.ReadFile(m.freeModelsPath())
	if err == nil {
		var c freeModelCache
		if json.Unmarshal(data, &c) == nil && len(c.Models) > 0 &&
			time.Since(c.FetchedAt) < freeCacheTTL {
			return c.Models
		}
	}
	return kiloFreeModels()
}

// refreshFreeModels fetches the live catalog, keeps the zero-priced chat models, and caches
// them. It never fails the caller: on an error the old cache or the bundled list stays in use.
// Returns true when the cache changed.
func (m *Manager) refreshFreeModels(ctx context.Context) bool {
	ctx, cancel := context.WithTimeout(ctx, 20*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, kiloModelsURL, nil)
	if err != nil {
		return false
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return false
	}
	defer resp.Body.Close()
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return false
	}
	var cat struct {
		Data []struct {
			ID          string                 `json:"id"`
			Name        string                 `json:"name"`
			Pricing     map[string]interface{} `json:"pricing"`
			Context     int64                  `json:"context_length"`
			TopProvider struct {
				Context int64 `json:"context_length"`
			} `json:"top_provider"`
			Architecture struct {
				Output []string `json:"output_modalities"`
			} `json:"architecture"`
		} `json:"data"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&cat); err != nil {
		return false
	}
	models := make([]CustomModel, 0, 32)
	for _, entry := range cat.Data {
		id := strings.TrimSpace(entry.ID)
		if id == "" || !priceIsZero(entry.Pricing["prompt"]) {
			continue
		}
		// Skip image, audio, video and embedding endpoints: a coding agent needs chat + tools.
		lower := strings.ToLower(id)
		for _, skip := range []string{"lyria", "tts", "image", "video", "embedding", "whisper"} {
			if strings.Contains(lower, skip) {
				id = ""
				break
			}
		}
		if id == "" {
			continue
		}
		out := entry.Architecture.Output
		if len(out) > 0 {
			text := false
			for _, o := range out {
				if strings.EqualFold(o, "text") {
					text = true
				}
			}
			if !text {
				continue
			}
		}
		ctxLen := entry.Context
		if ctxLen <= 0 {
			ctxLen = entry.TopProvider.Context
		}
		name := strings.TrimSpace(entry.Name)
		if name == "" {
			name = id
		}
		models = append(models, CustomModel{ID: id, Name: name, ContextLength: ctxLen})
	}
	if len(models) == 0 {
		return false
	}
	sort.Slice(models, func(i, j int) bool { return models[i].ID < models[j].ID })
	if len(models) > 48 {
		models = models[:48]
	}

	m.provMu.Lock()
	defer m.provMu.Unlock()
	old, _ := os.ReadFile(m.freeModelsPath())
	next, _ := json.Marshal(freeModelCache{FetchedAt: time.Now().UTC(), Models: models})
	if string(old) == string(next) {
		return false
	}
	if err := writePrivate(m.freeModelsPath(), freeModelCache{FetchedAt: time.Now().UTC(), Models: models}); err != nil {
		return false
	}
	return true
}

func priceIsZero(v interface{}) bool {
	switch x := v.(type) {
	case float64:
		return x == 0
	case json.Number:
		f, err := x.Float64()
		return err == nil && f == 0
	case string:
		f, err := strconv.ParseFloat(x, 64)
		return err == nil && f == 0
	}
	return false
}
