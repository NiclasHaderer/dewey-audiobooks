package app

import (
	"bufio"
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"runtime"
	"strings"

	"github.com/NiclasHaderer/dewey-audiobooks/cli/gen/commands"
	"github.com/spf13/cobra"
)

// Set by the release build with -ldflags "-X .../app.Version=v1.2.3"
var Version = "dev"

const (
	releasesPage = "https://github.com/NiclasHaderer/dewey-audiobooks/releases"
	releasesAPI  = "https://api.github.com/repos/NiclasHaderer/dewey-audiobooks/releases"
)

func updateCommand() *cobra.Command {
	var tag string
	cmd := &cobra.Command{
		Use:   "update",
		Short: "Update dewey to the latest release",
		Long: `Update dewey to the latest release, or to the release given with --version.

dewey replaces its own executable, so it has to be allowed to write to the directory it is installed in.`,
		Example: `$ dewey update
$ dewey update --version v0.2.0`,
		Args: commands.Args(),
		RunE: func(cmd *cobra.Command, _ []string) error {
			executable, err := os.Executable()
			if err == nil {
				executable, err = filepath.EvalSymlinks(executable)
			}
			if err != nil {
				return fmt.Errorf("Could not find the dewey executable to replace: %w", err)
			}
			return update(cmd.Context(), http.DefaultClient, releasesAPI, executable, tag, cmd.OutOrStdout())
		},
	}
	cmd.Flags().StringVar(&tag, "version", "", "Install this `release` instead of the latest, like v0.2.0")
	return cmd
}

type release struct {
	Tag    string `json:"tag_name"`
	Assets []struct {
		Name string `json:"name"`
		URL  string `json:"browser_download_url"`
	} `json:"assets"`
}

func update(ctx context.Context, client *http.Client, releases string, executable string, tag string, out io.Writer) error {
	target := releases + "/latest"
	if tag != "" {
		target = releases + "/tags/" + url.PathEscape(tag)
	}
	body, err := download(ctx, client, target)
	if err != nil {
		if tag != "" && errors.As(err, new(notFound)) {
			return fmt.Errorf("There is no release %s, the releases are listed at %s", tag, releasesPage)
		}
		return fmt.Errorf("Could not look up the release: %w", err)
	}
	var found release
	if err := json.Unmarshal(body, &found); err != nil {
		return fmt.Errorf("Could not read the release: %w", err)
	}
	if found.Tag == Version {
		fmt.Fprintf(out, "dewey %s is already installed\n", Version)
		return nil
	}

	name := assetName()
	assets := map[string]string{}
	for _, asset := range found.Assets {
		assets[asset.Name] = asset.URL
	}
	if assets[name] == "" || assets[checksums] == "" {
		return fmt.Errorf("Release %s has no build for %s/%s, see %s", found.Tag, runtime.GOOS, runtime.GOARCH, releasesPage)
	}
	sums, err := download(ctx, client, assets[checksums])
	if err != nil {
		return fmt.Errorf("Could not download the checksums of %s: %w", found.Tag, err)
	}
	binary, err := download(ctx, client, assets[name])
	if err != nil {
		return fmt.Errorf("Could not download %s: %w", name, err)
	}
	sum := sha256.Sum256(binary)
	if expected, ok := checksum(sums, name); !ok || expected != hex.EncodeToString(sum[:]) {
		return fmt.Errorf("The download of %s does not match its checksum in %s, so dewey was not changed", name, found.Tag)
	}
	if err := replace(executable, binary); err != nil {
		return fmt.Errorf("Could not replace %s: %w. Run dewey update as a user that can write there", executable, err)
	}
	fmt.Fprintf(out, "Updated dewey from %s to %s\n", Version, found.Tag)
	return nil
}

const checksums = "SHA256SUMS"

// The release workflow uploads the builds under these names, and install.sh and install.ps1 download them by them
func assetName() string {
	name := "dewey-" + runtime.GOOS + "-" + runtime.GOARCH
	if runtime.GOOS == "windows" {
		name += ".exe"
	}
	return name
}

func checksum(sums []byte, name string) (string, bool) {
	lines := bufio.NewScanner(bytes.NewReader(sums))
	for lines.Scan() {
		hash, file, found := strings.Cut(lines.Text(), "  ")
		if found && file == name {
			return hash, true
		}
	}
	return "", false
}

type notFound string

func (e notFound) Error() string { return string(e) }

func download(ctx context.Context, client *http.Client, target string) ([]byte, error) {
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, target, nil)
	if err != nil {
		return nil, err
	}
	response, err := client.Do(request)
	if err != nil {
		return nil, err
	}
	defer response.Body.Close()
	switch {
	case response.StatusCode == http.StatusNotFound:
		return nil, notFound(target + " does not exist")
	case response.StatusCode != http.StatusOK:
		return nil, fmt.Errorf("%s answered %s", target, response.Status)
	}
	return io.ReadAll(response.Body)
}

// The new binary is written next to the old one, so the rename that swaps them stays on one file system and is atomic
func replace(executable string, binary []byte) error {
	file, err := os.CreateTemp(filepath.Dir(executable), ".dewey-update-*")
	if err != nil {
		return err
	}
	defer os.Remove(file.Name())
	if _, err := file.Write(binary); err != nil {
		file.Close()
		return err
	}
	if err := file.Close(); err != nil {
		return err
	}
	if err := os.Chmod(file.Name(), 0o755); err != nil {
		return err
	}
	// Windows does not let a running executable be overwritten or deleted, only renamed. The renamed one stays behind
	// until the next update removes it.
	if runtime.GOOS != "windows" {
		return os.Rename(file.Name(), executable)
	}
	old := executable + ".old"
	_ = os.Remove(old)
	if err := os.Rename(executable, old); err != nil {
		return err
	}
	// Without the old one back, a failed swap would leave no dewey to run the update again with
	if err := os.Rename(file.Name(), executable); err != nil {
		_ = os.Rename(old, executable)
		return err
	}
	return nil
}
