package app

import (
	"fmt"
	"strings"

	"github.com/spf13/cobra"
	"github.com/spf13/pflag"
)

const agentGuide = `dewey is the command line client of a Dewey audiobook server. Each server has libraries, and each library has its own books, authors, series, genres and narrators.

START
  dewey auth status                                        Check the login
  dewey libraries list --json id,name                      Get the library ids
  dewey libraries search --query "good omens" --jq '.books[] | {id, libraryId, title}'
  dewey <command> <subcommand> --help                      Arguments, body, JSON fields and types of a command

  If you are not logged in, ask the user to run dewey auth login --url <server> or to set DEWEY_URL and DEWEY_TOKEN. Do not ask them to paste the token into the chat.

READING
  Use --json <fields> or --jq <expression>, not the default table. --json without fields lists the available ones.
  Most commands take a library id and then the id of the item. Genres and narrators go by name instead. Items carry their own id and libraryId.
  Commands with --limit and --offset return 20 items by default as {items, total, offset, limit}. To read everything, raise --limit or page with --offset until you have total items.
  me continue-listening, me next-in-series and me listened-books return a plain list, cut off at --limit.
  libraries search returns at most 5 books, 5 authors and 5 series across all libraries, and autocomplete at most 30 items of one library. Neither says when there are more, so use list to see everything.
  Search with --query, because the server does not support --author, --book and --series yet.
  Positions and durations are in milliseconds.

CHANGING
  Nothing asks for confirmation, not even dewey libraries delete. Show the user what you are about to change and wait for their approval.
  Pass --body as inline JSON, @file or - for stdin. Unknown fields are rejected, so check BODY in --help first.
  edit keeps the fields you leave out, and null clears a field that can be null. A list replaces the whole old list, so send the items to keep too.
  What you read is not always what you write. Books are read with authors as [{id, name}] and series as [{id, title, index}], but edited with authors as ["<id>"] and series as [{"id": "<id>", "index": 1}].
  cover, or image for an author, takes the URL of an image, which the server downloads, or a base64 data: URL.
  Every field you change on a book, author or series is locked, so scans and matches no longer update it. Send only what has to change. {"unlock": ["TITLE"]} hands a field back to them, and --help lists the names.
  Changing the books of an author or series locks AUTHORS or SERIES on those books instead. Unlocking CHAPTERS drops the edited chapters right away.
  authors create and series create make a hidden item that is deleted after a day unless a book uses it. Keep the id from the response and add it to a book with books edit right away.
  auto-match applies the best result from the metadata agents right away. To choose yourself, use dewey metadata search-books and edit the book with what you picked.
  jobs start returns before the work is done. Without libraryIds it runs for every library.

ERRORS
  Errors go to stderr. Exit code 1 is a failure, 2 is cancelled, and 4 means not logged in or the token was rejected, so stop and tell the user.
  An error ending in "not allowed to do this" means that the account or token lacks the permission. Tell the user instead of looking for a way around it.
  A warning about the API version means that dewey and the server are from different releases, which can explain odd failures.

COMMANDS
`

func agentTopic(root *cobra.Command) *cobra.Command {
	return &cobra.Command{
		Use:   "agents",
		Short: "Quickstart for AI agents, with every command on one page",
		Long:  agentGuide + indent(strings.Join(commandIndex(root), "\n")),
	}
}

func commandIndex(cmd *cobra.Command) []string {
	if !cmd.HasSubCommands() {
		return []string{synopsis(cmd) + "  # " + cmd.Short}
	}
	var lines []string
	for _, sub := range cmd.Commands() {
		lines = append(lines, commandIndex(sub)...)
	}
	return lines
}

func synopsis(cmd *cobra.Command) string {
	line := strings.TrimSuffix(cmd.UseLine(), " [flags]")
	cmd.LocalFlags().VisitAll(func(flag *pflag.Flag) {
		if _, required := flag.Annotations[cobra.BashCompOneRequiredFlag]; required {
			name, _ := pflag.UnquoteUsage(flag)
			line += fmt.Sprintf(" --%s <%s>", flag.Name, name)
		}
	})
	return line
}
