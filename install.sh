#!/bin/sh
# Installs the dewey CLI on Linux and macOS, and sets up tab completion and PATH for zsh, bash and fish:
#   curl -fsSL https://raw.githubusercontent.com/NiclasHaderer/dewey-audiobooks/main/install.sh | sh
# DEWEY_VERSION installs that release instead of the latest, DEWEY_INSTALL_DIR into that directory instead of
# ~/.local/bin, and DEWEY_NO_SHELL_SETUP=1 leaves the shells alone. Later updates go through dewey update.
set -eu

releases=https://github.com/NiclasHaderer/dewey-audiobooks/releases
dir=${DEWEY_INSTALL_DIR:-$HOME/.local/bin}
data=${XDG_DATA_HOME:-$HOME/.local/share}
config=${XDG_CONFIG_HOME:-$HOME/.config}

case $(uname -s) in
Linux) os=linux ;;
Darwin) os=darwin ;;
*)
	echo "There is no dewey build for $(uname -s). On Windows, run install.ps1 in PowerShell." >&2
	exit 1
	;;
esac
case $(uname -m) in
x86_64 | amd64) arch=amd64 ;;
arm64 | aarch64) arch=arm64 ;;
*)
	echo "There is no dewey build for $(uname -m), the releases are listed at $releases" >&2
	exit 1
	;;
esac

if [ -n "${DEWEY_VERSION:-}" ]; then
	download=$releases/download/$DEWEY_VERSION
else
	download=$releases/latest/download
fi
name=dewey-$os-$arch
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

for file in "$name" SHA256SUMS; do
	if ! curl -fsSL -o "$tmp/$file" "$download/$file"; then
		echo "Could not download $download/$file, the releases are listed at $releases" >&2
		exit 1
	fi
done
if command -v sha256sum >/dev/null; then sha256='sha256sum'; else sha256='shasum -a 256'; fi
if ! (cd "$tmp" && grep "  $name\$" SHA256SUMS | $sha256 -c - >/dev/null); then
	echo "The download of $name does not match its checksum, so nothing was installed" >&2
	exit 1
fi

mkdir -p "$dir"
chmod +x "$tmp/$name"
mv "$tmp/$name" "$dir/dewey"
echo "Installed $("$dir/dewey" --version) to $dir/dewey"

if [ "${DEWEY_NO_SHELL_SETUP:-}" = 1 ]; then
	echo "For tab completion, see dewey completion --help"
	exit 0
fi

marker='# Added by the dewey installer'

# Says what to add when the file cannot be written, like a home-manager config that links into the read-only Nix store
append() {
	file=$1
	lines=$2
	if [ -f "$file" ] && grep -qF "$marker" "$file"; then
		return
	fi
	if mkdir -p "$(dirname "$file")" 2>/dev/null && printf '\n%s\n%s\n' "$marker" "$lines" 2>/dev/null >>"$file"; then
		echo "Added dewey to $file"
	else
		printf 'Could not write %s, add this to it yourself:\n%s\n' "$file" "$lines"
	fi
}

completion() {
	shell=$1
	file=$2
	if mkdir -p "$(dirname "$file")" 2>/dev/null && "$dir/dewey" completion "$shell" >"$file" 2>/dev/null; then
		echo "Installed $shell completion to $file"
	else
		echo "Could not write $file, for $shell completion see dewey completion $shell --help"
	fi
}

case ":$PATH:" in
*":$dir:"*) on_path=true ;;
*) on_path=false ;;
esac
login_shell=$(basename "${SHELL:-}")

# Each shell that is the login shell or already has a config gets set up, which creates the config of the login shell
# on a new Mac, where there is no ~/.zshrc yet
zshrc=${ZDOTDIR:-$HOME}/.zshrc
if [ "$login_shell" = zsh ] || [ -f "$zshrc" ]; then
	completion zsh "$data/zsh/site-functions/_dewey"
	lines="fpath=(\"$data/zsh/site-functions\" \$fpath)
autoload -Uz _dewey
(( \$+functions[compdef] )) || { autoload -Uz compinit && compinit }
compdef _dewey dewey"
	if [ "$on_path" = false ]; then lines="export PATH=\"$dir:\$PATH\"
$lines"; fi
	append "$zshrc" "$lines"
fi

# bash-completion 2, which the completion script needs anyway, loads it from there on the first tab. macOS's bash 3.2
# has no bash-completion, Homebrew's bash and bash-completion@2 do.
if [ "$os" = darwin ]; then bashrc=$HOME/.bash_profile; else bashrc=$HOME/.bashrc; fi
if [ "$login_shell" = bash ] || [ -f "$bashrc" ]; then
	completion bash "$data/bash-completion/completions/dewey"
	echo "Tab completion in bash needs bash-completion 2, from your package manager or Homebrew's bash-completion@2"
	if [ "$on_path" = false ]; then append "$bashrc" "export PATH=\"$dir:\$PATH\""; fi
fi

# fish loads completions from there on the first tab, and runs everything in conf.d on start
if [ "$login_shell" = fish ] || [ -d "$config/fish" ]; then
	completion fish "$config/fish/completions/dewey.fish"
	if [ "$on_path" = false ]; then append "$config/fish/conf.d/dewey.fish" "fish_add_path \"$dir\""; fi
fi

case $login_shell in
zsh | bash | fish) echo "Run exec $login_shell or open a new terminal to use dewey with tab completion" ;;
*) echo "For tab completion in $login_shell, see dewey completion --help" ;;
esac
