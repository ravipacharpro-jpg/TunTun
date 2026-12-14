package handlers

import (
	"reflect"
	"testing"
)

func TestAgyPromptArgs(t *testing.T) {
	got := agyPromptArgs(agyPromptRequest{
		Prompt:       "hello",
		Model:        "gemini-3-pro",
		Effort:       "high",
		Mode:         "auto",
		Conversation: "conv-1",
	})
	want := []string{
		"--print", "hello", "--output-format", "text",
		"--model", "gemini-3-pro", "--effort", "high", "--mode", "auto",
		"--conversation", "conv-1",
	}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("agyPromptArgs = %q, want %q", got, want)
	}
}

func TestCleanAgyPromptErrorAuth(t *testing.T) {
	raw := "ERROR: logging before google.Init: I1214 blah\nwarning: --mode auto is not available\nAuthentication required. Please visit the URL to log in:\n  https://accounts.google.com/o/oauth2/auth?...\nWaiting for authentication (timeout 60s)...\nError: authentication timed out."
	if got := cleanAgyPromptError(raw, "fallback"); got != agySignInHint {
		t.Fatalf("cleanAgyPromptError = %q, want sign-in hint", got)
	}
}

func TestCleanAgyPromptErrorStripsNoise(t *testing.T) {
	raw := "ERROR: logging before google.Init: blah\nnormal failure line\nwarning: something"
	got := cleanAgyPromptError(raw, "fallback")
	if got != "normal failure line" {
		t.Fatalf("cleanAgyPromptError = %q", got)
	}
}

func TestAgyPromptArgsMinimal(t *testing.T) {
	got := agyPromptArgs(agyPromptRequest{Prompt: "hi"})
	want := []string{"--print", "hi", "--output-format", "text"}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("agyPromptArgs = %q, want %q", got, want)
	}
}
