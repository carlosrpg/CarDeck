# Working in CarDeck

Read `docs/ARCHITECTURE.md` first; it is the contract between the parts. Change it in the same PR when a decision changes.

## Every change is a pull request

1. Branch from an up-to-date `main` in this checkout. **No git worktrees and no second clones.** Several
   writers may share this checkout when each owns separate files; one integrator alone edits shared files and uses git.
2. Commit, push, open the PR. Its text says what was built, how it was tested, and what is not yet seen on the car.
3. Two reviewers, neither the author, read the diff and run what they need. Each records a verdict with
   `scripts/review.sh <pr> a|b approve|changes <file>`. A new commit needs both verdicts again.
4. `scripts/merge.sh <pr>` merges only with CI and both reviews green on the last commit. Never merge another way.

Reviewers do not edit code. A review blocks only for: wrong behaviour, broken safety rule, missing part of the task, missing test for risky
logic, or a contract break. Say exactly what to change.

## Identity

Commits as `carlosrpg <759671+carlosrpg@users.noreply.github.com>` (set in this repo's git config). For `gh` and `git push` use the
`carlosrpg` account: `export GH_TOKEN=$(gh auth token --user carlosrpg)`. Never `gh auth switch`. No other personal, employer or
private server names in any file, commit or PR.
Known exception: the squash commits that GitHub makes when merging carry the account's own address, until the owner turns on e-mail
privacy in the account's settings. Until then `gh pr merge --author-email` with the noreply address is refused as invalid.

## Build

JDK 21: `export JAVA_HOME="/c/Program Files/Microsoft/jdk-21.0.6.7-hotspot"`. Always `--offline`: only libraries already in the
Gradle cache. **Add no dependency.** `./gradlew.bat --offline app:testDebugUnitTest app:lintDebug app:assembleDebug`; check the exit code.
JSON is `org.json`. Compose is pinned in the version catalog; keep it.

## Emulator

Use the SDK's adb first on PATH (`$LOCALAPPDATA/Android/Sdk/platform-tools`). `Jaecoo_J7_Portrait_API_30` is the default; apps run as
user 10 (`--user 10`). If an emulator is already running it is the owner's: do not close it. Checks come in few, large rounds, when
most of the work is there, not for each PR; fix what a round finds in one go. A PR that was not seen on the emulator says so.
Never run anything against a real car or send a real message.
A real device may be connected to this PC over wireless adb: always export `ANDROID_SERIAL=emulator-5554` (or the emulator's own serial)
and never run a bare adb command.

## Style

The smallest code that does the whole job. No abstraction for one use. Comments only for why. Pure logic gets JVM tests (JUnit 5, Truth).
All text in `strings.xml`, English and pt-BR. Kotlin official style, 140 columns.
