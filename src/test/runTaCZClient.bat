@echo off
setlocal
pushd "%~dp0..\.." || exit /b 1
call ".\gradlew.bat" runTaCZClient %*
set "result=%errorlevel%"
popd
exit /b %result%
