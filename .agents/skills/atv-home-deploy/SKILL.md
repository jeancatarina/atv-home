---
name: atv-home-deploy
description: Build, push to main and install the atv-home app on the Sony BRAVIA TV (adb), plus how the Tarefas (chores) code is laid out. Use when asked to "push main", "instalar na TV", "compilar o APK" or to fix bugs in the Tarefas page (chores.html, Chores.kt, ChoresServer.kt).
---

# atv-home: push, build and install on the TV

## Gotchas learned the hard way

- **The working tree is often shared with another session** (e.g. unfinished PiggyBank work touching `Chores.kt`, `ChoresServer.kt`, `chores.html`). Run `git status` first. Never commit someone else's half-done files: a partial commit breaks the build. To commit only your own hunks without touching the working tree: save `git show HEAD:<file>` copies in a temp dir, reapply your edits there, then `GIT_INDEX_FILE=/tmp/x.idx git read-tree HEAD`, `git hash-object -w` + `git update-index --cacheinfo` per file, `git commit`, `git push origin HEAD:main`, and finally `git reset -q` on the real index.
- Commits: English subject, authored only by jeancatarina, no `Co-Authored-By`.
- **No `java` on PATH** (`/usr/bin/java` is a stub). Use `JAVA_HOME=/Users/jean/.local/jdk17/jdk-17.0.21+9/Contents/Home`.
- **`/usr/local/bin/adb` hangs in the agent sandbox.** Use the SDK one: `/usr/local/share/android-commandlinetools/platform-tools/adb` (`sdk.dir` is in `local.properties`).
- The TV IP changes: README says `192.168.1.3`, it was `192.168.1.250` on 2026-12-17. Find it with `arp -a` then `nc -z -G 2 192.168.1.X 5555` over the listed IPs; the one with 5555 open is the TV (Sony BRAVIA 4K UR2).

## Build a clean release APK (without the other session's files)

```sh
cd /Users/jean/dev/atv-home
git worktree add -q --detach /tmp/atv-build HEAD && cp local.properties /tmp/atv-build/
cd /tmp/atv-build && JAVA_HOME=/Users/jean/.local/jdk17/jdk-17.0.21+9/Contents/Home \
  ./gradlew :app:assembleRelease --offline -q    # ~12 min on this Mac: run in background, no polling
cp app/build/outputs/apk/release/app-release.apk /tmp/atv-home-release.apk
cd /Users/jean/dev/atv-home && git worktree remove --force /tmp/atv-build
```

Unit tests: `./gradlew :social-core:test --tests '*ChoresTest*' --offline` (same JAVA_HOME).

## Install on the TV (only when the user says the TV is free)

`install -r` restarts the app and interrupts whatever is playing. If the user asks, leave the TV off afterwards.

```sh
A=/usr/local/share/android-commandlinetools/platform-tools/adb; T=<ip>:5555
$A connect $T && $A -s $T install -r /tmp/atv-home-release.apk
$A -s $T shell input keyevent KEYCODE_SLEEP        # standby; check: dumpsys power | grep mWakefulness
$A disconnect $T; $A kill-server; rm /tmp/atv-home-release.apk
```

Note: `A -s $T` must be written with `$A` unquoted in a variable that holds only the path (do not put `-s` inside the variable).

## Tarefas (chores) map

- Rules, no clock/disk: `social-core/src/main/kotlin/dev/jean/atvhome/chores/Chores.kt` (`mark`, `due`, `missed`, `calendar`, `turnOn`). `GRACE_DAYS = 2` = "forgot to tick" offers; `EDIT_DAYS = 60` = how far back a check-in can be fixed by hand.
- HTTP state for the phone: `ChoresServer.kt` (`stateJson`: per chore `missed`, `missedBy`, `log`).
- Phone UI (served by the TV): `app/src/main/assets/chores.html` (vanilla JS). "Esqueceu de marcar?" only shows days whose turn was the current person; old days are fixed in Editar tarefa → "Corrigir dias antigos".
- Chores shared in turns ("revezando"): the turn per date comes from `Schedule.index`; always filter per-person lists by turn, not by membership in `chore.who`.
