# Backup Control

Multiplatform application and server to supervise a backup server

----

## Setup (with docker compose)

### Suggested file structure:
```text
backupControl
├── backup.sh                   ⬅ Script that does the backups
├── backupControl-server.jar    ⬅ ShadowJar generated from this repository
├── backupControl.db            ⬅ TBD: Should be auto-generated, if not exist (not working yet)
├── commands.json               ⬅ See below for template
├── docker-compose.yml          ⬅ See below for template
├── runPipeCommands.log         ⬅ Just an (initially) empty file
├── runPipeCommands.sh          ⬅ See below for template
└── commandPipe                 ⬅ Create with `mkfifo commandPipe`
```

### File templates:
#### backup.sh
```shell
#!/bin/bash
export PATH="/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"

# Paths
LOG_FILE="/YOUR/PATH/TO/backup.log" # Log file path
LOG_FILES_DIR="/YOUR/PATH/TO/logs"  # Log files dir path

# Starting WG connection
wg-quick up /etc/wireguard/home.conf
if \[ $? -eq 0 \]; then
    echo "WireGuard connection successful" >> "$LOG_FILE"
else
    echo "WireGuard connection failed" >> "$LOG_FILE"
fi
sleep 3

# Start timestamp
START_TIME="$(date)"

# Run rsync with reduced verbosity and log only errors and summary
rsync -azv --info=STATS2 --log-file="$LOG_FILE" root@mainServer:/mnt/nas/ /mnt/backup/
RSYNC_EXIT_CODE=$?

# Check the exit status of the rsync command
if \[ $RSYNC_EXIT_CODE -eq 0 \]; then
    echo "Backup completed successfully" >> "$LOG_FILE"
else
    echo "Backup failed" >> "$LOG_FILE"
fi

echo "$START_TIME" >> "$LOG_FILE"
echo "$(date)" >> "$LOG_FILE"

wg-quick down /etc/wireguard/home.conf

# Move log file into logs directory
current_date=$(date +"%Y-%m-%d")
mkdir -p "$LOG_FILES_DIR"
chown <USER>:<USER_GROUP> "$LOG_FILE"
mv "$LOG_FILE" "/YOUR/PATH/TO/${current_date}_backup.log"
```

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
