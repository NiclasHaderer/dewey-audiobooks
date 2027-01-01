package app

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/NiclasHaderer/dewey-audiobooks/cli/gen/client"
	"github.com/NiclasHaderer/dewey-audiobooks/cli/gen/commands"
	"github.com/NiclasHaderer/dewey-audiobooks/cli/internal/config"
	"github.com/spf13/cobra"
)

type IO struct {
	In  io.Reader
	Out io.Writer
	Err io.Writer
}

func Run(ctx context.Context, configPath string, getenv func(string) string, args []string, streams IO) int {
	var serverVersion <-chan string
	root := newRoot(configPath, getenv, &serverVersion)
	root.SetArgs(args)
	root.SetIn(streams.In)
	root.SetOut(streams.Out)
	root.SetErr(streams.Err)
	cmd, err := root.ExecuteContextC(ctx)
	code := exitCode(ctx, err)
	if code != 0 {
		report(streams.Err, cmd, err, code)
	}
	// An unreachable server would hold the version up until its timeout, only to fail it as well
	if serverVersion != nil && code != 2 && !errors.As(err, new(*url.Error)) {
		warnAboutAPIVersion(streams.Err, <-serverVersion)
	}
	return code
}

// Runs next to the command's own request, so the check makes no command wait longer than its slower one
func askAPIVersion(c *client.Client) <-chan string {
	version := make(chan string, 1)
	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		server, err := c.GetApiVersion(ctx)
		if err != nil {
			version <- ""
			return
		}
		version <- server.Version
	}()
	return version
}

// A server on another API version can reject requests, or answer them without fields dewey expects and with fields it
// ignores, which reads like bugs in dewey even when the command succeeds
func warnAboutAPIVersion(out io.Writer, version string) {
	if version == "" || version == client.APIVersion {
		return
	}
	output := commands.OutputTo(out)
	fmt.Fprintln(out, output.Wrap(fmt.Sprintf(
		"\nThe server speaks API version %s, but this dewey was built for %s. Run dewey update for the latest dewey, "+
			"or dewey update --version <release> for the release your server runs.",
		version, client.APIVersion,
	), 0))
}

type notLoggedIn string

func (e notLoggedIn) Error() string { return string(e) }

func exitCode(ctx context.Context, err error) int {
	var unauthorized *client.APIError
	switch {
	case err == nil:
		return 0
	case ctx.Err() != nil:
		return 2
	case errors.As(err, new(notLoggedIn)),
		errors.As(err, &unauthorized) && unauthorized.Status == http.StatusUnauthorized:
		return 4
	default:
		return 1
	}
}

func report(out io.Writer, cmd *cobra.Command, err error, code int) {
	var usage commands.UsageError
	var apiError *client.APIError
	var unreachable *url.Error
	output := commands.OutputTo(out)
	message := output.Printable(err.Error())
	say := func(format string, args ...any) { fmt.Fprintln(out, output.Wrap(fmt.Sprintf(format, args...), 0)) }
	switch {
	case code == 2:
		say("Cancelled")
	case code == 4:
		say("%s", message)
		say("To log in, create a token under Settings > Access tokens in the web app and run dewey auth login --url <server>.")
	case errors.As(err, &usage):
		say("%s\n", strings.TrimRight(message, "\n"))
		if cmd != nil {
			_ = printUsage(out, cmd)
		}
	case errors.As(err, &apiError) && apiError.Status == http.StatusForbidden:
		say("%s. Your account or access token is not allowed to do this.", message)
	case errors.As(err, &unreachable):
		target, _, _ := strings.Cut(unreachable.URL, "/api")
		say("Could not reach the server at %s: %v.", target, rootCause(unreachable.Err))
		say("Check that the server is running and that --url, DEWEY_URL or the saved login point to it.")
	default:
		say("%s", message)
	}
}

// Drops the dial tcp and address wrappers, which say nothing to a person
func rootCause(err error) error {
	for {
		next := errors.Unwrap(err)
		if next == nil {
			return err
		}
		err = next
	}
}

func newRoot(configPath string, getenv func(string) string, serverVersion *<-chan string) *cobra.Command {
	root := &cobra.Command{
		Use:   "dewey",
		Short: "Work with a Dewey audiobook server",
		Long: `Work with a Dewey audiobook server

AI agents: run dewey help agents first.`,
		Version: Version + " (API " + client.APIVersion + ")",
		Example: `$ dewey auth login --url http://localhost:8080
$ dewey libraries list
$ dewey books list <library-id> --jq '.items[].title'`,
		Args:          cobra.ArbitraryArgs,
		RunE:          commands.Group,
		SilenceUsage:  true,
		SilenceErrors: true,
	}
	var flags config.Settings
	root.PersistentFlags().StringVar(&flags.URL, "url", "", "The `server` to talk to, like http://localhost:8080")
	root.PersistentFlags().StringVar(&flags.Token, "token", "", "The access `token` to log in with")
	root.PersistentFlags().BoolP("help", "h", false, "Show help for command")

	api := func() (*client.Client, error) {
		settings, err := config.Resolve(flags, getenv, configPath)
		if err != nil {
			return nil, err
		}
		c, err := newClient(settings)
		if err == nil && *serverVersion == nil {
			*serverVersion = askAPIVersion(c)
		}
		return c, err
	}
	commands.Register(root, api)
	root.AddCommand(authCommand(configPath, &flags, getenv), updateCommand())
	root.AddCommand(agentTopic(root))
	root.AddCommand(topics()...)
	root.InitDefaultCompletionCmd()
	// cobra's help finds the root for any word, as the root takes arguments to report unknown commands, and would show
	// the root's help for a misspelled topic and exit 0
	root.SetHelpCommand(&cobra.Command{
		Use:   "help [command]",
		Short: "Help about any command",
		RunE: func(_ *cobra.Command, args []string) error {
			target, rest, err := root.Find(args)
			if err != nil {
				return err
			}
			if len(rest) > 0 {
				return commands.Group(target, rest)
			}
			return target.Help()
		},
	})
	root.SetHelpFunc(func(cmd *cobra.Command, _ []string) { _ = printHelp(cmd.OutOrStdout(), cmd) })
	root.SetFlagErrorFunc(commands.FlagError)
	root.SetVersionTemplate("dewey {{.Version}}\n")
	return root
}

func newClient(settings config.Settings) (*client.Client, error) {
	if settings.URL == "" {
		return nil, notLoggedIn("No server set. Pass --url, set DEWEY_URL or run dewey auth login.")
	}
	if parsed, err := url.Parse(settings.URL); err != nil || (parsed.Scheme != "http" && parsed.Scheme != "https") || parsed.Host == "" {
		return nil, fmt.Errorf("%q is not a server address, pass one with its scheme like http://localhost:8080", settings.URL)
	}
	c := client.New(settings.URL)
	c.Authorize = func(request *http.Request) error {
		if settings.Token == "" {
			return notLoggedIn("No access token set. Pass --token, set DEWEY_TOKEN or run dewey auth login.")
		}
		request.Header.Set("Authorization", "Bearer "+settings.Token)
		return nil
	}
	return c, nil
}
