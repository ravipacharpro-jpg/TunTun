package opencode

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"
	"time"
)

// Bundled anonymous gateways must be in the generated config on a fresh install, with no apiKey
// (an apiKey of "none" sends Authorization: Bearer none and keyless gateways answer 401).
func TestBundledKeylessProvidersInConfig(t *testing.T) {
	home := t.TempDir()
	m := NewManager(home, home, "")
	if err := m.writeConfig(); err != nil {
		t.Fatal(err)
	}
	data, err := os.ReadFile(m.configPath())
	if err != nil {
		t.Fatal(err)
	}
	var cfg struct {
		Providers map[string]struct {
			Settings map[string]string          `json:"settings"`
			Models   map[string]json.RawMessage `json:"models"`
		} `json:"providers"`
	}
	if err := json.Unmarshal(data, &cfg); err != nil {
		t.Fatal(err)
	}
	for _, id := range []string{"kilo-free", "freeai", "ovh-free", "vireonix", "llm7", "pollinations"} {
		p, ok := cfg.Providers[id]
		if !ok {
			t.Fatalf("bundled provider %s missing from config", id)
		}
		if _, has := p.Settings["apiKey"]; has {
			t.Fatalf("bundled provider %s must not have apiKey: %v", id, p.Settings)
		}
		if len(p.Models) == 0 {
			t.Fatalf("bundled provider %s has no models", id)
		}
	}

	// Defaults live in the generated config only; the user's saved provider list stays empty.
	res := doJSON(t, m, http.MethodGet, "/api/opencode/custom-providers", "")
	if n := len(res["providers"].([]interface{})); n != 0 {
		t.Fatalf("saved custom list should stay empty, got %d", n)
	}
}

// A user-added no_auth provider takes the same keyless route; a normal keyed provider is untouched.
func TestNoAuthProviderOmitsApiKey(t *testing.T) {
	home := t.TempDir()
	m := NewManager(home, home, "")

	res := doJSON(t, m, http.MethodPost, "/api/opencode/custom-providers",
		`{"name":"Anon Gateway","base_url":"https://anon.example/v1","no_auth":true,"models":[{"id":"m"}]}`)
	if res["success"] != true {
		t.Fatalf("add no_auth provider: %v", res)
	}
	res = doJSON(t, m, http.MethodPost, "/api/opencode/custom-providers",
		`{"name":"Keyed Gateway","base_url":"https://keyed.example/v1","api_key":"sk-test","models":[{"id":"m"}]}`)
	if res["success"] != true {
		t.Fatalf("add keyed provider: %v", res)
	}

	data, err := os.ReadFile(m.configPath())
	if err != nil {
		t.Fatal(err)
	}
	var cfg struct {
		Providers map[string]struct {
			Settings map[string]string `json:"settings"`
		} `json:"providers"`
	}
	if err := json.Unmarshal(data, &cfg); err != nil {
		t.Fatal(err)
	}
	if _, has := cfg.Providers["anon-gateway"].Settings["apiKey"]; has {
		t.Fatalf("no_auth provider must omit apiKey: %v", cfg.Providers["anon-gateway"].Settings)
	}
	if got := cfg.Providers["keyed-gateway"].Settings["apiKey"]; got != "sk-test" {
		t.Fatalf("keyed provider apiKey = %q", got)
	}
}

// The live catalog keeps only zero-priced chat models; paid and non-text endpoints are dropped.
func TestRefreshFreeModelsFiltersZeroPrice(t *testing.T) {
	oldURL := kiloModelsURL
	defer func() { kiloModelsURL = oldURL }()
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte(`{"data":[
			{"id":"nvidia/new-free:free","name":"New Free","pricing":{"prompt":"0","completion":"0"},"context_length":256000,"architecture":{"output_modalities":["text"]}},
			{"id":"paid/model","name":"Paid","pricing":{"prompt":"1","completion":"2"},"architecture":{"output_modalities":["text"]}},
			{"id":"free/image","name":"Image","pricing":{"prompt":"0","completion":"0"},"architecture":{"output_modalities":["image"]}},
			{"id":"google/lyria-free","name":"Audio","pricing":{"prompt":"0","completion":"0"},"architecture":{"output_modalities":["audio"]}}
		]}`))
	}))
	defer srv.Close()
	kiloModelsURL = srv.URL + "/models"

	home := t.TempDir()
	m := NewManager(home, home, "")
	if !m.refreshFreeModels(context.Background()) {
		t.Fatal("refresh should have cached the free models")
	}
	data, err := os.ReadFile(m.freeModelsPath())
	if err != nil {
		t.Fatal(err)
	}
	var cache freeModelCache
	if err := json.Unmarshal(data, &cache); err != nil {
		t.Fatal(err)
	}
	if len(cache.Models) != 1 || cache.Models[0].ID != "nvidia/new-free:free" {
		t.Fatalf("unexpected cached models: %+v", cache.Models)
	}
	if time.Since(cache.FetchedAt) > time.Minute {
		t.Fatalf("cache timestamp not fresh: %v", cache.FetchedAt)
	}
	if err := m.writeConfig(); err != nil {
		t.Fatal(err)
	}
	cfgData, _ := os.ReadFile(m.configPath())
	var cfg struct {
		Providers map[string]struct {
			Models map[string]json.RawMessage `json:"models"`
		} `json:"providers"`
	}
	if err := json.Unmarshal(cfgData, &cfg); err != nil {
		t.Fatal(err)
	}
	if _, ok := cfg.Providers["kilo-free"].Models["nvidia/new-free:free"]; !ok {
		t.Fatalf("refreshed model missing from generated config: %+v", cfg.Providers["kilo-free"].Models)
	}
}

func TestFreeOnlyPolicies(t *testing.T) {
	home := t.TempDir()
	m := NewManager(home, home, "")
	if err := m.writeConfig(); err != nil {
		t.Fatal(err)
	}
	read := func() []map[string]string {
		data, _ := os.ReadFile(m.configPath())
		var cfg struct {
			Policies []map[string]string `json:"policies"`
		}
		if err := json.Unmarshal(data, &cfg); err != nil {
			t.Fatal(err)
		}
		return cfg.Policies
	}
	policies := read()
	hasDeny, hasAllow := false, false
	for _, p := range policies {
		if p["action"] == "provider.use" && p["resource"] == "*" && p["effect"] == "deny" {
			hasDeny = true
		}
		if p["action"] == "provider.use" && p["resource"] == "kilo-free" && p["effect"] == "allow" {
			hasAllow = true
		}
	}
	if !hasDeny || !hasAllow {
		t.Fatalf("free-only policies missing: %+v", policies)
	}

	if err := writePrivate(m.freeOnlyPath(), freeOnlySetting{Enabled: false}); err != nil {
		t.Fatal(err)
	}
	if err := m.writeConfig(); err != nil {
		t.Fatal(err)
	}
	for _, p := range read() {
		if p["action"] == "provider.use" {
			t.Fatalf("disabled free-only must not emit provider policies: %+v", p)
		}
	}
}

func TestDefaultModelIsFree(t *testing.T) {
	home := t.TempDir()
	m := NewManager(home, home, "")
	if err := m.writeConfig(); err != nil {
		t.Fatal(err)
	}
	data, _ := os.ReadFile(m.configPath())
	var cfg struct {
		Model string `json:"model"`
	}
	if err := json.Unmarshal(data, &cfg); err != nil {
		t.Fatal(err)
	}
	if cfg.Model != "opencode/hy4-flash-free" {
		t.Fatalf("default model = %q, want a free one", cfg.Model)
	}
}

func TestGitCredentialEnv(t *testing.T) {
	os.Unsetenv("GITHUB_TOKEN")
	os.Unsetenv("GH_TOKEN")
	os.Unsetenv("GITHUB_PERSONAL_ACCESS_TOKEN")
	if got := gitCredentialEnv(); len(got) != 0 {
		t.Fatalf("no token should add no git config: %v", got)
	}
	t.Setenv("GITHUB_TOKEN", "secret-value")
	got := gitCredentialEnv()
	if len(got) != 3 || got[0] != "GIT_CONFIG_COUNT=1" {
		t.Fatalf("unexpected git config env: %v", got)
	}
	if !strings.HasPrefix(got[1], "GIT_CONFIG_KEY_0=url.https://x-access-token:secret-value@github.com/") ||
		got[2] != "GIT_CONFIG_VALUE_0=https://github.com/" {
		t.Fatalf("github URL rewrite missing: %v", got[1:])
	}
}
