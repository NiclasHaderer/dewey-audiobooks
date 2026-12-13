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

func failingServer(t *testing.T, apiVersion string) string {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/version", func(w http.ResponseWriter, _ *http.Request) {
		fmt.Fprintf(w, `{"version": %q}`, apiVersion)
	})
	mux.HandleFunc("/", func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusBadRequest)
		fmt.Fprint(w, `{"status": 400, "error": "Unexpected field"}`)
	})
	server := httptest.NewServer(mux)
	t.Cleanup(server.Close)
	return server.URL
}

func TestAFailureOnAServerWithAnotherAPIVersionSaysToUpdate(t *testing.T) {
	r := dewey(t, "", "--url", failingServer(t, "0.0.0"), "--token", "t", "me", "view")

	fails(t, r, "The server speaks API version 0.0.0, but this dewey was built for "+client.APIVersion)
}

func TestAFailureOnAServerWithTheSameAPIVersionSaysNothingAboutIt(t *testing.T) {
	r := dewey(t, "", "--url", failingServer(t, client.APIVersion), "--token", "t", "me", "view")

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
