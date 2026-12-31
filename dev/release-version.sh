#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Says which version a build on GitHub carries. Nothing in the repository holds the version: it follows from the
# last release and from where the change came.
#
#   release-version.sh code <version>            the versionCode of a version name
#   release-version.sh main <last> <branch>      the version after <branch> was merged into main; <last> is the last
#                                                release, as "0.2.3"
#   release-version.sh tag <last> <tag> <branches>
#                                                checks a tag for a build to try out, as "v0.3.0-feature.1", against
#                                                the branches that hold its commit (one per line)
#                                                and the last release: after 0.2.3 a bug build is 0.2.4-bug.N and a
#                                                feature build 0.3.0-feature.N
#
# Prints name=, code= and prerelease= lines; ends with an explanation and status 1 for what is not allowed.
set -euo pipefail

die() { echo "release-version: $*" >&2; exit 1; }

# No leading zeros: "0.2.03" would be a second name for 0.2.3, with the same versionCode.
NUMBER='(0|[1-9][0-9]{0,3})'
STABLE="^$NUMBER\\.$NUMBER\\.$NUMBER\$"
PRE="^$NUMBER\\.$NUMBER\\.$NUMBER-(feature|bug)\\.([1-9][0-9]?)\$"

# major * 1 000 000 + minor * 10 000 + patch * 100 + stage. A release has stage 99, a build to try out its number,
# so the release of a version is above every build to try out of it and below everything of the next.
code() {
    local stage=99
    if [[ $1 =~ $STABLE ]]; then :
    elif [[ $1 =~ $PRE ]]; then stage=${BASH_REMATCH[5]}; (( stage <= 98 )) || die "$1: at most 98 builds to try out per version"
    else die "'$1' is no version like 1.2.3, 1.2.3-feature.4 or 1.2.3-bug.4"; fi
    (( BASH_REMATCH[2] <= 99 && BASH_REMATCH[3] <= 99 )) || die "$1: the second and third number go up to 99"
    # Android takes no versionCode above 2 100 000 000.
    (( BASH_REMATCH[1] <= 2099 )) || die "$1: the first number goes up to 2099"
    echo $(( 10#${BASH_REMATCH[1]} * 1000000 + 10#${BASH_REMATCH[2]} * 10000 + 10#${BASH_REMATCH[3]} * 100 + 10#$stage ))
}

# The code first and on its own: a version that has none must end the script, not print a name without a code.
out() { local number; number=$(code "$1") || exit 1; echo "name=$1"; echo "code=$number"; echo "prerelease=$2"; }

case "${1:-}" in
code)
    code "${2:?version}"
    ;;
main)
    last=${2:?last release}; branch=${3:?merged branch}
    [[ $last =~ $STABLE ]] || die "the last release '$last' is no version like 1.2.3"
    major=${BASH_REMATCH[1]}; minor=${BASH_REMATCH[2]}; patch=${BASH_REMATCH[3]}
    case "$branch" in
    hotfix/*) next="$major.$minor.$((patch + 1))" ;;
    develop) next="$major.$((minor + 1)).0" ;;
    release/*)
        next="$major.$((minor + 1)).0"
        # A release branch that names a version decides it, which is how the first number goes up.
        named=${branch#release/}
        # What begins like a version is meant as one: "release/1.0" must not quietly become the next second number.
        if [[ $named =~ ^v?[0-9] ]]; then
            named=${named#v}
            [[ $named =~ $STABLE ]] ||
                die "'$branch' begins like a version but names none: a release branch is release/1.2.3 or has a name without a number in front, as release/next"
            new=$(code "$named"); old=$(code "$last")
            (( new > old )) || die "release/$named is not above the last release $last"
            next=$named
        fi
        ;;
    *) die "main takes changes from develop, release/* and hotfix/* only, not from '$branch'" ;;
    esac
    out "$next" false
    ;;
tag)
    last=${2:?last release}; tag=${3:?tag}; branches=${4-}
    name=${tag#v}
    [[ $tag == v* && $name =~ $PRE ]] || die "'$tag' is no tag for a build to try out, like v1.2.3-feature.4 or v1.2.3-bug.4"
    kind=${BASH_REMATCH[4]}; version=${name%%-*}
    new=$(code "$name"); old=$(code "$last")
    (( new > old )) || die "$tag is not above the last release $last"
    # A build to try out is one of the version that comes next, so that no two builds share a versionCode and the
    # release that follows is above it: a bug build of the next third number, a feature build of the next second
    # one, or of the version a release branch with its commit names.
    [[ $last =~ $STABLE ]] || die "the last release '$last' is no version like 1.2.3"
    case "$kind" in
    bug) expected="${BASH_REMATCH[1]}.${BASH_REMATCH[2]}.$((BASH_REMATCH[3] + 1))" ;;
    feature) expected="${BASH_REMATCH[1]}.$((BASH_REMATCH[2] + 1)).0" ;;
    esac
    if [[ $version != "$expected" ]]; then
        [[ $kind == feature ]] && grep -Eqx "release/v?${version//./\\.}" <<<"$branches" ||
            die "$tag: after $last a $kind build is one of $expected, as v$expected-$kind.1"
    fi
    case "$kind" in
    feature) allowed='^(develop|feature/.+|release/.+)$' ;;
    bug) allowed='^(hotfix/.+|bugfix/.+)$' ;;
    esac
    grep -Eq "$allowed" <<<"$branches" || die "$tag: a $kind build is cut from ${allowed//[\^\$()]/}, and its commit is on none of them"
    out "$name" true
    ;;
*)
    die "usage: release-version.sh code <version> | main <last> <branch> | tag <last> <tag> <branches>"
    ;;
esac
