package app_test

import (
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"

	"github.com/NiclasHaderer/dewey-audiobooks/cli/gen/client"
	"github.com/NiclasHaderer/dewey-audiobooks/cli/internal/apptest"
)

func dewey(t *testing.T, stdin string, args ...string) apptest.Result {
	return apptest.CLI{Config: filepath.Join(t.TempDir(), "config.json")}.Pipe(stdin, args...)
}

func fails(t *testing.T, r apptest.Result, message string) {
	t.Helper()
	if r.Code == 0 || !strings.Contains(r.Stderr, message) {
		t.Fatalf("expected an error saying %q, got %d %q", message, r.Code, r.Stderr)
	}
}

func TestATypoInACommandGetsASuggestion(t *testing.T) {
	fails(t, dewey(t, "", "boks"), "Did you mean this?\n\tbooks")
}

func TestHelpForAnUnknownTopicFails(t *testing.T) {
	fails(t, dewey(t, "", "help", "bogus"), `Unknown command "bogus"`)
}

func TestHelpForACommandShowsItsHelp(t *testing.T) {
	r := dewey(t, "", "help", "books", "list")

	if r.Code != 0 || !strings.Contains(r.Stdout, "dewey books list <library-id>") {
		t.Fatalf("expected the help of books list, got %d %q %q", r.Code, r.Stdout, r.Stderr)
	}
}

func TestAServerWithoutASchemeIsRejected(t *testing.T) {
	fails(t, dewey(t, "", "--url", "localhost:8080", "--token", "t", "me", "view"), "like http://localhost:8080")
}

// Answers every request but the version one with the status and body
func fakeServer(t *testing.T, apiVersion string, status int, body string) string {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/version", func(w http.ResponseWriter, _ *http.Request) {
		fmt.Fprintf(w, `{"version": %q}`, apiVersion)
	})
	mux.HandleFunc("/", func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(status)
		fmt.Fprint(w, body)
	})
	server := httptest.NewServer(mux)
	t.Cleanup(server.Close)
	return server.URL
}

func TestACommandOnAServerWithAnotherAPIVersionSucceedsAndSaysToUpdate(t *testing.T) {
	server := fakeServer(t, "0.0.0", http.StatusOK, `{"id": "1", "username": "me"}`)

	r := dewey(t, "", "--url", server, "--token", "t", "me", "view", "--json", "username")

	if r.Code != 0 || !strings.Contains(r.Stdout, `"me"`) {
		t.Fatalf("expected the command to succeed, got %d %q %q", r.Code, r.Stdout, r.Stderr)
	}
	warning := "The server speaks API version 0.0.0, but this dewey was built for " + client.APIVersion
	if !strings.Contains(r.Stderr, warning) {
		t.Fatalf("expected a warning saying %q, got %q", warning, r.Stderr)
	}
}

func TestAFailureOnAServerWithTheSameAPIVersionSaysNothingAboutIt(t *testing.T) {
	server := fakeServer(t, client.APIVersion, http.StatusBadRequest, `{"status": 400, "error": "Unexpected field"}`)

	r := dewey(t, "", "--url", server, "--token", "t", "me", "view")

	fails(t, r, "Unexpected field")
	if strings.Contains(r.Stderr, "API version") {
		t.Fatalf("expected no word about the API version, got %q", r.Stderr)
	}
}

func TestVersionNamesTheAPIVersion(t *testing.T) {
	r := dewey(t, "", "--version")

	if r.Code != 0 || r.Stdout != "dewey dev (API "+client.APIVersion+")\n" {
		t.Fatalf("expected the version, got %d %q %q", r.Code, r.Stdout, r.Stderr)
	}
}

func TestLoginRejectsAnEmptyToken(t *testing.T) {
	fails(t, dewey(t, "\n", "auth", "login", "--url", "http://localhost:1"), "The access token is empty")
}
