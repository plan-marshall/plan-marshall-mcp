# CLAUDE.md

@AGENTS.md

Claude Code specifics, in addition to the shared guidance above.

## Build Commands

Where `.plan/execute-script.py` exists (it is not tracked, so a fresh clone lacks it), run every Maven build of
`AGENTS.md` through it, passing the `./mvnw` arguments as `--command-args`:

```bash
python3 .plan/execute-script.py plan-marshall:build-maven:maven run --command-args "verify -Ppre-commit"
```

Use a Bash timeout of 600000 ms for builds, and analyze each build's TOON result (`status`,
`errors[N]{file,line,message,category}`, `log_file`).

## Tool Usage

- Read, change and create files with the Read, Edit and Write tools, not with shell commands such as `cat` or `echo`.
- Search with the Glob and Grep tools where the session has them, otherwise with `find`, `grep` and `ls` through Bash.
- `.plan/temp/` is covered by the `Edit(.plan/**)` permission, so writing there raises no prompt.
- To open a file for the user: `code <path>` if `TERM_PROGRAM=vscode`, otherwise `open <path>`.
