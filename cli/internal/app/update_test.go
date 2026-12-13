package app

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"runtime"
	"strings"
	"testing"
)

const newBinary = "the new dewey"

type releaseServer struct {
	*httptest.Server
	sums string
}

// Serves the latest release and the older ones, every one with the same build
func serveRelease(t *testing.T, latest string, older ...string) *releaseServer {
	asset := assetName()
	sum := sha256.Sum256([]byte(newBinary))
	s := &releaseServer{sums: hex.EncodeToString(sum[:]) + "  " + asset + "\n"}
	mux := http.NewServeMux()
	s.Server = httptest.NewServer(mux)
	t.Cleanup(s.Close)
	page := func(tag string) http.HandlerFunc {
		return func(w http.ResponseWriter, _ *http.Request) {
			fmt.Fprintf(w, `{"tag_name": %q, "assets": [
				{"name": %q, "browser_download_url": %q},
				{"name": "SHA256SUMS", "browser_download_url": %q}
			]}`, tag, asset, s.URL+"/download/"+asset, s.URL+"/download/SHA256SUMS")
		}
	}
	mux.HandleFunc("GET /releases/latest", page(latest))
	for _, tag := range append(older, latest) {
		mux.HandleFunc("GET /releases/tags/"+tag, page(tag))
	}
	mux.HandleFunc("GET /download/"+asset, func(w http.ResponseWriter, _ *http.Request) { fmt.Fprint(w, newBinary) })
	mux.HandleFunc("GET /download/SHA256SUMS", func(w http.ResponseWriter, _ *http.Request) { fmt.Fprint(w, s.sums) })
	return s
}

func installed(t *testing.T) string {
	executable := filepath.Join(t.TempDir(), "dewey")
	if err := os.WriteFile(executable, []byte("the old dewey"), 0o755); err != nil {
		t.Fatal(err)
	}
	return executable
}

func runUpdate(s *releaseServer, executable string, tag string) (string, error) {
	var out bytes.Buffer
	err := update(context.Background(), s.Client(), s.URL+"/releases", executable, tag, &out)
	return out.String(), err
}

func contents(t *testing.T, path string) string {
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

func TestUpdateReplacesTheExecutableWithTheLatestRelease(t *testing.T) {
	executable := installed(t)

	out, err := runUpdate(serveRelease(t, "v9.0.0"), executable, "")

	if err != nil || out != "Updated dewey from dev to v9.0.0\n" {
		t.Fatalf("expected the update to succeed, got %q %v", out, err)
	}
	if got := contents(t, executable); got != newBinary {
		t.Fatalf("expected the executable to be replaced, it contains %q", got)
	}
	if info, _ := os.Stat(executable); runtime.GOOS != "windows" && info.Mode().Perm()&0o100 == 0 {
		t.Fatalf("expected the new executable to be executable, its mode is %v", info.Mode())
	}
}

func TestUpdateInstallsTheGivenRelease(t *testing.T) {
	executable := installed(t)

	out, err := runUpdate(serveRelease(t, "v9.0.0", "v1.0.0"), executable, "v1.0.0")

	if err != nil || out != "Updated dewey from dev to v1.0.0\n" {
		t.Fatalf("expected the update to v1.0.0, got %q %v", out, err)
	}
	if got := contents(t, executable); got != newBinary {
		t.Fatalf("expected the executable to be replaced, it contains %q", got)
	}
}

func TestUpdateToAnUnknownReleaseSaysWhereTheReleasesAre(t *testing.T) {
	_, err := runUpdate(serveRelease(t, "v1.0.0"), installed(t), "v0.0.1")

	if err == nil || !strings.Contains(err.Error(), "There is no release v0.0.1, the releases are listed at") {
		t.Fatalf("expected an unknown release to be named, got %v", err)
	}
}

func TestUpdateKeepsTheExecutableWhenTheChecksumDiffers(t *testing.T) {
	executable := installed(t)
	s := serveRelease(t, "v9.0.0")
	s.sums = strings.Repeat("0", 64) + "  " + assetName() + "\n"

	_, err := runUpdate(s, executable, "")

	if err == nil || !strings.Contains(err.Error(), "does not match its checksum") {
		t.Fatalf("expected a checksum error, got %v", err)
	}
	if got := contents(t, executable); got != "the old dewey" {
		t.Fatalf("expected the executable to stay as it was, it contains %q", got)
	}
	if entries, _ := os.ReadDir(filepath.Dir(executable)); len(entries) != 1 {
		t.Fatalf("expected nothing but the executable next to it, found %v", entries)
	}
}

func TestUpdateLeavesTheInstalledReleaseAlone(t *testing.T) {
	executable := installed(t)

	out, err := runUpdate(serveRelease(t, Version), executable, "")

	if err != nil || out != "dewey dev is already installed\n" {
		t.Fatalf("expected no update, got %q %v", out, err)
	}
	if got := contents(t, executable); got != "the old dewey" {
		t.Fatalf("expected the executable to stay as it was, it contains %q", got)
	}
}
