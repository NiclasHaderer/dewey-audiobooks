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

func TestJqGetsNoEscapeSequencesFromTheServerOnATerminal(t *testing.T) {
	response := `{"items":[{"id":12345678901234567890,"title":"Dune\u001b]52;c;ZXZpbA==\u0007\nPart Two"}]}`

	got, err := commands.Output{Terminal: true}.PrintableJSON([]byte(response))
	if err != nil {
		t.Fatal(err)
	}
	want := `{"items":[{"id":12345678901234567890,"title":"Dune]52;c;ZXZpbA==\nPart Two"}]}`
	if string(got) != want {
		t.Errorf("got %s, want %s", got, want)
	}
	if got, _ := (commands.Output{}).PrintableJSON([]byte(response)); string(got) != response {
		t.Errorf("a file or a pipe got %s instead of the response as it is", got)
	}
}
