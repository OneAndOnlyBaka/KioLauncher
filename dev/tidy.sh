#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Says what is no longer needed after a merge or a release. It only prints names; the build on GitHub and the hook
# dev/hooks/post-merge do the deleting.
#
#   tidy.sh branches <into> <prefix>     the branches feature/* and bugfix/* below <prefix> ("refs/heads/" or
#                                        "refs/remotes/origin/") that were merged into <into>: "<commit> <name>" each
#   tidy.sh releases <version>           of the tags on stdin, those of the builds to try out that <version>, just
#                                        published, takes the place of
set -euo pipefail

die() { echo "tidy: $*" >&2; exit 1; }
here=$(cd "$(dirname "$0")" && pwd)

case "${1:-}" in
branches)
    into=${2:?branch}; prefix=${3:?prefix}
    # A branch just begun, without a commit of its own, counts as merged for git as well. Its commit is one <into>
    # itself went through, though; that of a branch merged with --no-ff is not.
    own=$(git rev-list --first-parent "$into") || die "'$into' is no branch"
    git for-each-ref --merged "$into" --format='%(objectname) %(refname)' "${prefix}feature/" "${prefix}bugfix/" |
        while read -r commit ref; do
            grep -qx "$commit" <<<"$own" || echo "$commit ${ref#"$prefix"}"
        done
    ;;
releases)
    new=${2:?version}
    code=$("$here/release-version.sh" code "$new") || exit 1
    while read -r tag; do
        # Releases stay, whatever comes after them.
        [[ $tag =~ ^v([0-9.]+-(feature|bug))\.[0-9]+$ ]] || continue
        series=${BASH_REMATCH[1]}
        old=$("$here/release-version.sh" code "${tag#v}" 2>/dev/null) || continue
        (( old < code )) || continue
        # A release takes the place of every build before it, a build to try out only of those of its own series.
        if [[ $new != *-* || ${new%.*} == "$series" ]]; then echo "$tag"; fi
    done
    ;;
*)
    die "usage: tidy.sh branches <into> <prefix> | releases <version>"
    ;;
esac
