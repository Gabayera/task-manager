#!/usr/bin/env sh
# Builds and starts the Task Manager console application.
# Usage: ./run.sh [--plain] [data-directory]      (default: ./data)

set -eu

cd "$(dirname "$0")"

./build.sh

java -cp out/main com.taskmanager.Main "$@"
