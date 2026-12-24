package app

import (
	"testing"

	"github.com/NiclasHaderer/dewey-audiobooks/cli/gen/commands"
)

func TestATerminalGetsNoEscapeSequencesFromTheServer(t *testing.T) {
	title := "Dune\x1b]52;c;ZXZpbA==\x07 \u009b2J\nPart Two"

	if got, want := (commands.Output{Terminal: true}).Printable(title), "Dune]52;c;ZXZpbA== 2J\nPart Two"; got != want {
		t.Errorf("got %q, want %q", got, want)
	}
	if got := (commands.Output{}).Printable(title); got != title {
		t.Errorf("a file or a pipe got %q instead of the title as it is", got)
	}
}
