@echo off
rem ------------------------------------------------------------------
rem  Publishes this folder to github.com/newelski/android-remote-dongle
rem  using your own git login. Double-click it after Claude updates files.
rem  Every push starts a new APK build on GitHub.
rem ------------------------------------------------------------------
cd /d "%~dp0"

where git >nul 2>&1 || (echo Git is not installed or not on PATH. & pause & exit /b 1)

if not exist ".git" (
  echo First run: connecting this folder to GitHub...
  git init -b main
  git remote add origin https://github.com/newelski/android-remote-dongle.git
  git fetch origin
  git rev-parse --verify origin/main >nul 2>&1 && git reset origin/main
)

rem The build instructions live one folder up (Claude can't write .github folders directly)
if exist "..\build-apk.yml" (
  if not exist ".github\workflows" mkdir ".github\workflows"
  copy /y "..\build-apk.yml" ".github\workflows\build-apk.yml" >nul
)

git add -A
git diff --cached --quiet && (echo Nothing new to publish. & pause & exit /b 0)
git commit -m "Update from Claude"
git push -u origin main
if errorlevel 1 (
  echo.
  echo Push failed - see the message above.
) else (
  echo.
  echo Published. The APK build has started on GitHub - tell Claude.
)
pause
