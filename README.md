# Backup Control

Multiplatform application and server to supervise a backup server

----

## Docker Image Tags

Pre-built images are available at `ghcr.io/malteans/backup-control-server`:

| Tag | Description |
|-----|-------------|
| `:stable` | Latest release **without** "beta" in the tag name. Recommended for production. |
| `:latest` | Latest release, **including** beta versions. Recommended for testing. |
| `:vX.Y.Z` | Specific version (e.g. `:v1.0.0`). Always available for every tag. |

----

## Setup (with docker compose)

### Suggested file structure:
```text
backupControl
├── backupControl-server.jar    ⬅ ShadowJar generated from this repository (Not needed when using the GHCR pre-built image)
├── backupControl.db            ⬅ TBD: Should be auto-generated, if not exist (not working yet)
├── commands.json               ⬅ See below for template
├── docker-compose.yml          ⬅ See below for template
├── runPipeCommands.log         ⬅ Just an (initially) empty file
├── runPipeCommands.sh          ⬅ See below for template
└── commandPipe                 ⬅ Create with `mkfifo commandPipe`
```

### File templates:
#### commands.json
```json
{
  "pipePath": "/app/commandPipe",
  "commands": [
    {"name": "Hello World", "command": "touch \"Hello World!\""},
    {"name": "Start WireGuard", "command": "wg-quick up home"},
    {"name": "Stop WireGuard", "command": "wg-quick down home"}
  ]
}
```
#### docker-compose.yml
```yaml
services:
  server:
    image: eclipse-temurin:21-jdk-jammy
    container_name: backupControl-server
    restart: unless-stopped
    working_dir: /app
    volumes:
      - ./backupControl-server.jar:/app/server.jar:ro
      - ./backupControl.db:/app/backupControl.db
      - ./commands.json:/app/commands.json:ro
      - ./commandPipe:/app/commandPipe
      - /YOUR/LOGS/PATH:/app/logs
    environment:
      - API_TOKEN=YOUR_SECURE_API_TOKEN
    command: ["java", "-jar", "server.jar"]
    networks:
      - app-network
    
  cloudflared:
    container_name: cloudflared-tunnel
    image: cloudflare/cloudflared
    restart: unless-stopped
    command: tunnel run
    environment:
      - TUNNEL_TOKEN=YOUR_CLOUDFLARED_TUNNEL_TOKEN
    networks:
      - app-network

networks:
  app-network:
    driver: bridge
```
#### runPipeCommands.sh
* Dependency: `jq`. If not installed, install it with `sudo apt install jq` (or something similar adjusted to your OS)
* Auto-run by adding it as cronjob (`@reboot /YOUR/PATH/TO/runPipeCommands.sh >> /YOUR/PATH/TO/runPipeCommands.log 2>&1`)
  * With user permissions (e.g. `wg-quick` won't work): `crontab -e` 
  * With root permissions: `sudo crontab -e`. **IMPORTANT:** add `export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin` in the second line of the script, to avoid unknown command errors
```shell
#!/bin/bash
export PATH="/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin" # Optional, but recommended

set -u

CONFIG_FILE="/YOUR/PATH/TO/commands.json" # Replace
PIPE_PATH="/YOUR/PATH/TO/commandPipe"     # Replace

if ! command -v jq >/dev/null 2>&1; then
    echo "Error: jq is required but not installed." >&2
    exit 1
fi

while true; do
    raw_cmd="$(cat "$PIPE_PATH")"

    if [[ -z "$raw_cmd" ]]; then
        continue
    fi

    if [[ ! -f "$CONFIG_FILE" ]]; then
        echo "Warning: Configuration file not found: $CONFIG_FILE. Discarding command: $raw_cmd" >&2
        continue
    fi

    if jq -e --arg cmd "$raw_cmd" '.commands[]? | select(.command == $cmd)' "$CONFIG_FILE" >/dev/null 2>&1; then
        eval "$raw_cmd"
        echo "Info: Command executed: $raw_cmd"
    else
        echo "Warning: Command not permitted: $raw_cmd" >&2
    fi
done
```
