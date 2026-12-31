#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Tries dev/release-version.sh, dev/release-notes.sh, dev/check-push.sh and dev/tidy.sh with what they must take and what they must refuse, and ends
# with status 1 if one of them answers wrongly. Nothing outside a temporary directory is touched: the commits and
# branches they look at are made in repositories there.
#
#   dev/test-scripts.sh
#
# What check-push.sh is to find is put together here only when the test runs, in pieces, so that this file
# itself can be pushed.
set -uo pipefail

here=$(cd "$(dirname "$0")" && pwd)
VERSION=${RELEASE_VERSION:-$here/release-version.sh}
CHECK=${CHECK_PUSH:-$here/check-push.sh}

failed=0
passed=0
fail() { failed=$((failed + 1)); echo "FAILED: $*" >&2; }
pass() { passed=$((passed + 1)); }

# ---------------------------------------------------------------------------------------------------------------
# release-notes.sh

notes_file=$(mktemp)
printf '# Changelog\n\n## 0.4.0\n\nNew [thing](docs/a.md).\n\n## 0.4.0-feature.1\n\nTry it.\n\n## 0.3.0\n\n' > "$notes_file"
notes() { CHANGELOG=$notes_file "$here/release-notes.sh" "$@" 2>/dev/null; }
[[ $(notes 0.4.0) == "New [thing](https://github.com/OneAndOnlyBaka/KioLauncher/blob/v0.4.0/docs/a.md)." ]] && pass || fail "release-notes.sh 0.4.0 gave '$(notes 0.4.0)'"
[[ $(notes 0.4.0-feature.1 0.3.0) == "Try it."*"compare/v0.3.0...v0.4.0-feature.1)" ]] && pass || fail "release-notes.sh gave no link to the changes"
# A section that is missing or empty, and what is no version.
for bad in 0.5.0 0.4.0-feature.2 0.3.0 "" v0.4.0 0.4; do
    if out=$(notes "$bad"); then fail "release-notes.sh '$bad' was not refused: '$out'"; else pass; fi
done
rm -f "$notes_file"

# ---------------------------------------------------------------------------------------------------------------
# release-version.sh

# <what is expected on stdout, lines joined by a blank> <arguments>...
gives() {
    local expected=$1 got status
    shift
    got=$("$VERSION" "$@" 2>/dev/null | tr '\n' ' ')
    status=${PIPESTATUS[0]}
    got=${got% }
    if [[ $status -eq 0 && $got == "$expected" ]]; then pass
    else fail "release-version.sh $* gave '$got' (status $status), expected '$expected'"; fi
}

# <arguments>...: must end with status 1, an explanation, and not a single line a build could take for a version
refuses() {
    local out err status
    out=$("$VERSION" "$@" 2>/dev/null)
    status=$?
    err=$("$VERSION" "$@" 2>&1 >/dev/null)
    if [[ $status -eq 1 && -z $out && -n $err ]]; then pass
    else fail "release-version.sh $* was not refused cleanly: status $status, stdout '$out', stderr '$err'"; fi
}

# The version after a merge into main.
gives "name=0.3.0 code=30099 prerelease=false" main 0.2.3 develop
gives "name=0.2.4 code=20499 prerelease=false" main 0.2.3 hotfix/crash
gives "name=0.3.0 code=30099 prerelease=false" main 0.2.3 release/next
gives "name=1.0.0 code=1000099 prerelease=false" main 0.2.3 release/1.0.0
gives "name=1.0.0 code=1000099 prerelease=false" main 0.2.3 release/v1.0.0
gives "name=0.10.0 code=100099 prerelease=false" main 0.9.9 develop
gives "name=0.9.10 code=91099 prerelease=false" main 0.9.9 hotfix/x
gives "name=0.99.0 code=990099 prerelease=false" main 0.98.7 develop
gives "name=1.1.0 code=1010099 prerelease=false" main 1.0.99 develop
gives "name=0.2.9 code=20999 prerelease=false" main 0.2.8 hotfix/x
gives "name=2099.99.99 code=2099999999 prerelease=false" main 2099.99.98 hotfix/x

# Only develop, release/* and hotfix/* come to main.
for branch in main feature/x bugfix/x hotfixes/x release develop/x "" "hotfix" "Develop"; do
    refuses main 0.2.3 "$branch"
done
# A named release has to be above the last one.
refuses main 0.2.3 release/0.2.3
refuses main 0.2.3 release/0.2.2
refuses main 1.0.0 release/0.99.99
refuses main 0.2.3 release/0.100.0
refuses main 0.2.3 release/2100.0.0
# A release branch that begins like a version is one in full, or it would quietly become the next second number.
for branch in release/1.0 release/v1 release/1 release/1.0.0.0 release/v1.0 release/1.0.0-rc release/1.0.x release/1.0.00 \
    release/01.0.0 release/1.0.0/x release/2026-12 release/1x release/v2-design "release/1.0.0 "; do
    refuses main 0.2.3 "$branch"
done
# A name that is no number stays a name, also one that begins with a v.
for branch in release/photos release/vnext release/v release/next-1.0 release/x1.0.0 release/-1.0.0 release/.1 release/vv1.0.0; do
    gives "name=0.3.0 code=30099 prerelease=false" main 0.2.3 "$branch"
done
# No number may run past what a versionCode can hold; there must not be a name without a code then.
refuses main 0.99.3 develop
refuses main 0.99.3 release/next
refuses main 0.2.99 hotfix/x
# What is no version.
for last in "" 0.2 0.2.3.4 v0.2.3 0.2.3-bug.1 0.2.x "0.2.3 " 0.2.08 0.02.3 00.2.3 0.2.-3 99999999999999999999.0.0; do
    refuses main "$last" develop
    refuses main "$last" hotfix/x
done
refuses
refuses main
refuses main 0.2.3
refuses release 0.2.3 develop

# A build to try out.
gives "name=0.3.0-feature.1 code=30001 prerelease=true" tag 0.2.3 v0.3.0-feature.1 develop
gives "name=0.3.0-feature.2 code=30002 prerelease=true" tag 0.2.3 v0.3.0-feature.2 $'main\nfeature/photos'
gives "name=0.3.0-feature.98 code=30098 prerelease=true" tag 0.2.3 v0.3.0-feature.98 release/next
gives "name=0.2.4-bug.1 code=20401 prerelease=true" tag 0.2.3 v0.2.4-bug.1 bugfix/more-tests
gives "name=0.2.4-bug.98 code=20498 prerelease=true" tag 0.2.3 v0.2.4-bug.98 $'develop\nhotfix/crash'
gives "name=1.0.0-feature.5 code=1000005 prerelease=true" tag 0.99.99 v1.0.0-feature.5 release/1.0.0
gives "name=1.0.0-feature.1 code=1000001 prerelease=true" tag 0.2.3 v1.0.0-feature.1 $'develop\nrelease/v1.0.0'
# A build to try out belongs to the version that comes next, so that no two builds share a code.
refuses tag 0.99.99 v1.0.0-feature.5 develop
refuses tag 0.2.3 v0.2.4-feature.1 develop
refuses tag 0.2.3 v0.4.0-feature.1 develop
refuses tag 0.2.3 v5.0.0-feature.1 develop
refuses tag 0.2.3 v0.2.5-bug.1 bugfix/x
refuses tag 0.2.3 v0.3.0-bug.1 bugfix/x
refuses tag 0.2.3 v1.0.0-feature.1 release/1x0.0
refuses tag 0.2.3 v1.0.0-feature.1 release/1.0.0-rc
refuses tag 0.2.3 v1.0.0-bug.1 $'bugfix/x\nrelease/1.0.0'

# On the wrong branch, or on none.
refuses tag 0.2.3 v0.3.0-feature.1 bugfix/x
refuses tag 0.2.3 v0.3.0-feature.1 hotfix/x
refuses tag 0.2.3 v0.3.0-feature.1 main
refuses tag 0.2.3 v0.3.0-feature.1 ""
refuses tag 0.2.3 v0.3.0-feature.1
refuses tag 0.2.3 v0.3.0-feature.1 feature/
refuses tag 0.2.3 v0.3.0-feature.1 my-develop
refuses tag 0.2.3 v0.3.0-feature.1 developer
refuses tag 0.2.3 v0.3.0-feature.1 xfeature/y
refuses tag 0.2.3 v0.2.4-bug.1 develop
refuses tag 0.2.3 v0.2.4-bug.1 feature/x
refuses tag 0.2.3 v0.2.4-bug.1 main
refuses tag 0.2.3 v0.2.4-bug.1 $'main\ndevelop\nfeature/bugfix/x'
# Not above the last release: it would be offered to nobody, or put an older build over a newer one.
refuses tag 0.2.3 v0.2.3-bug.1 bugfix/x
refuses tag 0.2.3 v0.2.3-feature.98 develop
refuses tag 0.2.3 v0.1.9-feature.1 develop
refuses tag 1.0.0 v0.99.99-bug.98 bugfix/x
# At most 98 of them, so that the release itself stays above.
refuses tag 0.2.3 v0.2.4-bug.99 bugfix/x
refuses tag 0.2.3 v0.2.4-bug.100 bugfix/x
refuses tag 0.2.3 v0.2.4-bug.0 bugfix/x
refuses tag 0.2.3 v0.2.4-bug.01 bugfix/x
# Tags that are none for a build to try out. A release is made by a merge, never by a tag.
for tag in v0.2.4 0.2.4-bug.1 v0.2.4-bug v0.2.4-bug. v0.2.4-bug.x v0.2.4-rc.1 v0.2.4-BUG.1 v0.2-bug.1 v0.2.4-bug.1-2 \
    "v0.2.4-bug.1 " " v0.2.4-bug.1" vv0.2.4-bug.1 v0.2.04-bug.1 v0.100.0-feature.1 v0.3.100-feature.1 v v0.2.4-bug.1.2 \
    $'v0.2.4-bug.1\nv9.9.9' 'v0.2.4-bug.1;id' v2100.0.0-feature.1; do
    refuses tag 0.2.3 "$tag" $'develop\nbugfix/x'
done

# The versionCode of a version.
gives 20399 code 0.2.3
gives 20401 code 0.2.4-bug.1
gives 99 code 0.0.0
gives 1 code 0.0.0-feature.1
for bad in "" 1 1.2 1.2.3.4 v1.2.3 1.2.3-bug.99 1.2.3-bug.0 1.100.0 1.0.100 1.2.3-alpha.1 2100.0.0 01.2.3 1.2.3-bug; do
    refuses code "$bad"
done

# Whatever is installed is replaced only by something later: the codes rise along the life of the versions.
before=-1
for version in 0.0.0-feature.1 0.0.0 0.2.3 0.2.4-bug.1 0.2.4-bug.2 0.2.4-bug.98 0.2.4 0.2.99-bug.98 0.2.99 \
    0.3.0-feature.1 0.3.0-feature.98 0.3.0 0.99.99 1.0.0-feature.1 1.0.0 2099.99.99-bug.98 2099.99.99; do
    code=$("$VERSION" code "$version" 2>/dev/null) || code=
    if [[ $code =~ ^[0-9]+$ ]] && (( code > before && code <= 2100000000 )); then pass
    else fail "the code of $version is '$code', which is not above $before or too large for Android"; fi
    before=${code:-$before}
done
# And each release that can follow another is above it.
for last in 0.0.0 0.2.3 0.9.9 0.98.98 1.0.0 7.42.13; do
    old=$("$VERSION" code "$last")
    for branch in develop hotfix/x release/next; do
        new=$("$VERSION" main "$last" "$branch" 2>/dev/null | sed -n 's/^code=//p')
        if [[ -n $new ]] && (( new > old )); then pass; else fail "main $last $branch gives the code '$new', not above $old"; fi
    done
done

# ---------------------------------------------------------------------------------------------------------------
# check-push.sh

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# Neither the developer's settings nor hooks have a say in there.
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_SYSTEM=/dev/null
export GIT_AUTHOR_NAME=Somebody GIT_COMMITTER_NAME=Somebody
noreply=1234+somebody@users.noreply.github.com
export GIT_AUTHOR_EMAIL=$noreply GIT_COMMITTER_EMAIL=$noreply

repo=$work/repo
git init -q -b develop "$repo"
cd "$repo" || exit 2
mkdir -p dev app
echo '# Nothing is let through here.' > dev/check-push.allow
printf 'fun main() = println("Hello")\n' > app/Main.kt
git add . && git commit -q -m "Start"
base=$(git rev-parse HEAD)

# In pieces, see above.
net=192.168
private_address="$net.7.21"
ten_address="10"".1.2.3"
home_path="/ho""me/somebody/keys"
secret_word="pass""word"
token_word="to""ken"
mail_host="gm""ail.com"

# Starts a branch at the first commit for one case.
fresh() { git checkout -q -B case "$base" && mkdir -p docs app; }
commit() { git add -A . && git commit -q -m "${1:-Change something}" || fail "a case could not be set up: nothing was committed"; }

# <what the case is> <a piece of the expected report, or nothing for "nothing found"> [<range>]
check() {
    local what=$1 expected=$2 range=${3:-$base..HEAD} out status
    out=$("$CHECK" $range 2>&1)
    status=$?
    if [[ -z $expected ]]; then
        if [[ $status -eq 0 ]]; then pass; else fail "check-push.sh complained about $what: $out"; fi
    elif [[ $status -eq 1 && $out == *"$expected"* ]]; then pass
    else fail "check-push.sh did not find $what (status $status): $out"; fi
}

fresh
printf 'val server = "example.org"\nval address = "192.0.2.7"\nval version = "1.10.2.3"\n// password: String, token = null\n' > app/Fine.kt
printf 'Write to somebody@example.org, or see /home on the tablet.\n' > docs/guide.md
commit "Add harmless things"
check "harmless code and documentation" ""

fresh
check "an empty range" "" "$base..$base"

fresh
echo "val broker = \"$private_address\"" > app/Broker.kt
commit
check "a private address" "an address of a private network"

fresh
echo "connect($ten_address)" > app/Broker.kt
commit
check "an address in 10.x" "an address of a private network"

fresh
echo "Home networks often use $private_address." > docs/security.md
commit
check "a private network named in docs/security.md" ""

fresh
echo "x" > app/x.txt
commit "Fix the connection to $private_address"
check "a private address in a commit message" "the commit message"

fresh
echo "$secret_word = kx7!pqzz" > app/config.txt
commit
check "a password" "what looks like a password, a token or a key"

fresh
echo "$token_word: abcdefghijklmnopqrstuvwxyz0123" > app/config.txt
commit
check "a token" "what looks like a password, a token or a key"

fresh
echo "val api_key = \"hunter-two-zero\"" > app/Keys.kt
commit
check "a secret in quotes" "what looks like a secret in quotes"

fresh
printf -- '-----BEGIN RSA PRIVATE %s-----\n' KEY > app/id.txt
commit
check "a private key" "what looks like a password, a token or a key"

fresh
echo "sdk.dir=$home_path" > app/notes.txt
commit
check "a path of the developer" "a path or an e-mail address of somebody"

fresh
echo "Ask somebody@$mail_host" > docs/guide.md
commit
check "a private e-mail address" "a path or an e-mail address of somebody"

fresh
echo x > app/x.txt
git add -A . && GIT_AUTHOR_EMAIL="somebody@example.org" git commit -q -m "Change something"
check "an author who is not GitHub's noreply address" "an e-mail address that is not GitHub's noreply one"

fresh
echo x > app/x.txt
git add -A . && GIT_COMMITTER_EMAIL="somebody@users.noreply.github.com.example.org" git commit -q -m "Change something"
check "a committer who only looks like a noreply address" "an e-mail address that is not GitHub's noreply one"

for name in release.jks app/debug.keystore app/build/app.apk local.properties app/local.properties dev/.data/secret.txt \
    .claude/local.env CLAUDE.local.md .claude/settings.local.json cert.PEM "schl\303\274ssel.jks" "my key.p12"; do
    name=$(printf "$name")
    fresh
    mkdir -p "$(dirname "$name")"
    echo x > "$name"
    commit
    check "the file '$name'" "a file that does not belong in the repository"
done

# What one commit adds and the next removes is public all the same.
fresh
echo "val broker = \"$private_address\"" > app/Broker.kt
commit "Add the broker"
echo 'val broker = "example.org"' > app/Broker.kt
commit "Use a placeholder"
check "a private address that a later commit removed" "an address of a private network"

fresh
echo x > release.jks
commit "Add the key"
git rm -q release.jks
commit "Remove the key"
check "a key file that a later commit removed" "a file that does not belong in the repository"

# A line that itself begins like the head of a change is still a line.
fresh
printf '++ %s = kx7!pqzz\n++ %s\n' "$secret_word" "$private_address" > app/patch.txt
commit
check "a password in a line that begins with '++ '" "what looks like a password, a token or a key"
check "a private address in a line that begins with '++ '" "an address of a private network"

# What a merge brings by itself, in none of the commits it joins.
fresh
git checkout -q -b side
echo side > app/side.txt
commit "Work on the side"
git checkout -q case
echo here > app/here.txt
commit "Work here"
git merge -q --no-ff --no-commit side >/dev/null 2>&1
echo x > release.jks
echo "val broker = \"$private_address\"" > app/Broker.kt
echo "$home_path" > app/notes.txt
commit "Merge the side"
check "a key file added by a merge" "a file that does not belong in the repository"
check "a private address added by a merge" "an address of a private network"
check "a path of the developer added by a merge" "a path or an e-mail address of somebody"
git branch -q -D side

# A merge without anything of its own is no finding, whatever it joins was looked at where it was committed.
fresh
git checkout -q -b side
echo side > app/side.txt
commit "Work on the side"
git checkout -q case
echo here > app/here.txt
commit "Work here"
git merge -q --no-ff -m "Merge the side" side
check "a plain merge" ""
git branch -q -D side

# The list of what is fine as it is lets a line through, and only that line.
fresh
echo "val example = \"$private_address\"" > app/Example.kt
echo "val broker = \"$private_address\"" > app/Broker.kt
echo 'app/Example\.kt: val example = .*' >> dev/check-push.allow
commit
out=$("$CHECK" "$base..HEAD" 2>&1)
if [[ $? -eq 1 && $out == *"app/Broker.kt"* && $out != *"app/Example.kt"* ]]; then pass
else fail "the allow list did not let exactly its line through: $out"; fi

# Without arguments: everything that no branch on origin has yet.
fresh
git clone -q --bare "$repo" "$work/origin.git"
git remote add origin "$work/origin.git"
git fetch -q origin
check "nothing new compared with origin" "" " "
echo "val broker = \"$private_address\"" > app/Broker.kt
commit
out=$("$CHECK" 2>&1)
if [[ $? -eq 1 && $out == *"an address of a private network"* ]]; then pass
else fail "check-push.sh without arguments did not look at the new commit: $out"; fi

# A range git cannot make sense of must not pass for "nothing found".
"$CHECK" no-such-branch..HEAD >/dev/null 2>&1
if [[ $? -ne 0 ]]; then pass; else fail "check-push.sh took a range that does not exist for clean"; fi

# ---------------------------------------------------------------------------------------------------------------
# tidy.sh

# <expected, joined by blanks> <version> <tags>...
takes_the_place_of() {
    local expected=$1 version=$2 got
    shift 2
    got=$(printf '%s\n' "$@" | "$here/tidy.sh" releases "$version" | tr '\n' ' ')
    if [[ ${got% } == "$expected" ]]; then pass; else fail "tidy.sh releases $version of '$*' gave '$got', expected '$expected'"; fi
}
builds=(v0.2.3 v0.2.4-bug.1 v0.2.4-bug.2 v0.3.0-feature.1 v0.3.0-feature.9 v0.3.0-feature.10 v1.0.0-feature.1)
takes_the_place_of "v0.3.0-feature.1 v0.3.0-feature.9" 0.3.0-feature.10 "${builds[@]}"
takes_the_place_of "v0.2.4-bug.1" 0.2.4-bug.2 "${builds[@]}"
takes_the_place_of "v0.2.4-bug.1 v0.2.4-bug.2" 0.2.4 "${builds[@]}"
takes_the_place_of "v0.2.4-bug.1 v0.2.4-bug.2 v0.3.0-feature.1 v0.3.0-feature.9 v0.3.0-feature.10" 0.3.0 "${builds[@]}"
takes_the_place_of "" 1.0.0 v0.1.0 v0.2.3 v0.3.0 m1-something ""
if "$here/tidy.sh" releases nonsense <<<"v0.3.0-feature.1" >/dev/null 2>&1; then fail "tidy.sh took a version that is none"; else pass; fi

git init -q -b develop "$work/tidy"
cd "$work/tidy" || exit 2
git config core.hooksPath "$here/hooks"
# The hook looks for the script in the repository it runs in.
mkdir dev && cp "$here/tidy.sh" "$here/release-version.sh" dev/ && git add . && git commit -q -m "Start"
own_commit() { git checkout -q -b "$1" develop && git commit -q --allow-empty -m "Work on $1"; }
own_commit feature/open
own_commit release/next
own_commit bugfix/first
own_commit feature/second
git checkout -q develop
git branch feature/just-begun
merged() { "$here/tidy.sh" branches develop refs/heads/ | cut -d' ' -f2 | tr '\n' ' '; }
got=$(merged)
if [[ -z $got ]]; then pass; else fail "tidy.sh named '$got' before anything was merged"; fi
git -c core.hooksPath=/dev/null merge -q --no-ff -m "Merge" bugfix/first
git -c core.hooksPath=/dev/null merge -q --no-ff -m "Merge" release/next
got=$(merged)
if [[ $got == "bugfix/first " ]]; then pass; else fail "tidy.sh named '$got' after a merge of bugfix/first"; fi
git merge -q --no-ff -m "Merge" feature/second >/dev/null 2>&1
left=$(git for-each-ref --format='%(refname:short)' refs/heads | tr '\n' ' ')
if [[ $left == "develop feature/just-begun feature/open release/next " ]]; then pass; else fail "the hook post-merge left '$left'"; fi
# On another branch it keeps its hands off.
git checkout -q -b main develop~1 && git merge -q --no-ff -m "Merge" feature/open >/dev/null 2>&1
if git rev-parse -q --verify feature/open >/dev/null; then pass; else fail "the hook post-merge deleted a branch on main"; fi
if "$here/tidy.sh" branches no-such-branch refs/heads/ >/dev/null 2>&1; then fail "tidy.sh took a branch that does not exist"; else pass; fi

cd "$here" || exit 2
echo "test-scripts: $passed passed, $failed failed"
(( failed == 0 ))
