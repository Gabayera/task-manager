@echo off
rem Builds and starts the Task Manager console application.
rem Usage: run.bat [--plain] [data-directory]      (default: .\data)
setlocal

cd /d "%~dp0"

call build.bat
if errorlevel 1 exit /b 1

java -cp "out\main" com.taskmanager.Main %*

exit /b %ERRORLEVEL%
