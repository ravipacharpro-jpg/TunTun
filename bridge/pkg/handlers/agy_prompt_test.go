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

func TestAgyPromptArgsMinimal(t *testing.T) {
	got := agyPromptArgs(agyPromptRequest{Prompt: "hi"})
	want := []string{"--print", "hi", "--output-format", "text"}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("agyPromptArgs = %q, want %q", got, want)
	}
}
