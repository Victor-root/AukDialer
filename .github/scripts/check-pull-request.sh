#!/usr/bin/env bash
# check-pull-request.sh <base> <head>: the rules of CONTRIBUTING.md a machine can check on the commits in between.
set -euo pipefail
base=$(git merge-base "$1" "$2")
head=$2
failed=0

fail() {
    echo "::error title=$1::$2"
    failed=1
}

# By address or by full tool name: Claude, Jules and Devin are also people's first names.
ai='@anthropic\.com>|@openai\.com>|@cursor\.com>|@aider\.chat>|@ampcode\.com>|@opencode\.ai>|@all-hands\.dev>'
ai+='|[+<](copilot|gemini-cli)@users\.noreply\.github\.com>|qwen-coder@'
ai+='|(copilot[a-z-]*|claude|cursor|[a-z-]*codex[a-z-]*|gemini-code-assist|google-labs-jules|devin-ai-integration)\[bot\]'
ai+='|^(claude (code|opus|sonnet|haiku|fable)|chatgpt|(openai )?codex|(github )?copilot|cursor( agent)?|gemini( cli| code assist)?|google jules|devin ai|windsurf|aider)\b[^<]*<'
ai+='|\(aider\) *<'
generated='generated (with|by) \[?(claude|chatgpt|codex|(github )?copilot|cursor|gemini|jules|devin|windsurf|aider)\b'

for commit in $(git rev-list "$base..$head"); do
    title=$(git log -1 --format='%h "%s"' "$commit")
    people=$(git log -1 --format='%an <%ae>%n%cn <%ce>%n%(trailers:key=Co-authored-by,valueonly)' "$commit")
    if found=$(grep -iEm1 "$ai" <<< "$people"); then
        fail "AI as author" "$title names an AI as author or co-author: $found. Remove it from the commit, see CONTRIBUTING.md."
    elif found=$(git log -1 --format=%B "$commit" | grep -iEm1 "$generated"); then
        fail "AI as author" "$title says it was made by an AI: $found. Remove that line from the commit, see CONTRIBUTING.md."
    fi
done

version() { git show "$1:app/build.gradle" | grep -E '^ *(def (minutesTo2024|versionCodeValue|baseVersionName)|versionCode|versionName)\b'; }
if [ "$(version "$base")" != "$(version "$head")" ]; then
    fail "Version changed" "The version in app/build.gradle is only changed for a release: put it back as it was."
fi

[ $failed = 0 ] && echo "No AI among the authors, version left alone."
exit $failed
