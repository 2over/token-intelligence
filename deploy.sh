#!/usr/bin/env bash
set -euo pipefail

# 将此脚本与可执行 JAR 放在同一目录；可在此调整文件名和内存参数。
# 首次上传执行 chmod +x deploy.sh，之后执行 ./deploy.sh 即可启动。
APP_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
JAR_PATH="$APP_DIR/token-intelligence-1.0-SNAPSHOT.jar"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVA_OPTS=(-Xms256m -Xmx1g -Dfile.encoding=UTF-8)
PID_FILE="$APP_DIR/application.pid"
LOG_FILE="$APP_DIR/logs/application.log"

read_pid() {
    PID=""
    if [[ -f "$PID_FILE" ]]; then
        read -r PID < "$PID_FILE" || true
    fi
    [[ "$PID" =~ ^[1-9][0-9]*$ ]] && (( PID > 1 ))
}

# 检查 PID 对应的启动参数，避免停止 PID 被重用后的其他程序。
is_running() {
    read_pid && kill -0 "$PID" 2>/dev/null || return 1
    local arg previous=""
    # 逐个读取以 NUL 分隔的启动参数，避免 pipefail 下管道提前退出造成误判。
    while IFS= read -r -d '' arg; do
        if [[ "$previous" == "-jar" && "$arg" == "$JAR_PATH" ]]; then
            return 0
        fi
        previous="$arg"
    done < "/proc/$PID/cmdline" 2>/dev/null
    return 1
}

start() {
    if is_running; then
        echo "程序已运行，PID=$PID"
        return
    fi
    if [[ ! -f "$JAR_PATH" ]]; then
        echo "未找到 JAR：$JAR_PATH" >&2
        return 1
    fi
    if ! command -v "$JAVA_BIN" >/dev/null 2>&1; then
        echo "未找到 Java，请安装 Java 17 并配置 PATH 或 JAVA_HOME。" >&2
        return 1
    fi
    mkdir -p "$APP_DIR/logs"
    cd -- "$APP_DIR"
    # 子进程关闭锁文件描述符，确保脚本结束后其他管理命令可正常执行。
    nohup "$JAVA_BIN" "${JAVA_OPTS[@]}" -jar "$JAR_PATH" \
        >> "$LOG_FILE" 2>&1 < /dev/null 9>&- &
    PID=$!
    printf '%s\n' "$PID" > "$PID_FILE"
    sleep 2
    if is_running; then
        echo "进程已启动，PID=$PID；业务连接情况请查看日志：$LOG_FILE"
    else
        rm -f -- "$PID_FILE"
        echo "启动失败，最近日志如下：" >&2
        tail -n 50 "$LOG_FILE" >&2
        return 1
    fi
}

stop() {
    if ! is_running; then
        echo "程序未运行。"
        rm -f -- "$PID_FILE"
        return
    fi
    echo "正在停止程序，PID=$PID"
    kill -TERM "$PID"
    for ((i=0; i<30; i++)); do
        if ! is_running; then
            rm -f -- "$PID_FILE"
            echo "程序已停止。"
            return
        fi
        sleep 1
    done
    echo "30 秒内尚未退出，请查看日志；已保留 PID 文件。" >&2
    return 1
}

ACTION="${1:-start}"
case "$ACTION" in
    start|stop|restart|status) ;;
    logs)
        mkdir -p "$APP_DIR/logs"
        touch "$LOG_FILE"
        exec tail -n 100 -f "$LOG_FILE"
        ;;
    *) echo "用法：./deploy.sh {start|stop|restart|status|logs}（默认 start）" >&2; exit 1 ;;
esac

# 防止两个脚本同时启动应用。flock 由 Linux util-linux 提供。
if ! command -v flock >/dev/null 2>&1; then
    echo "缺少 flock，请安装 util-linux。" >&2
    exit 1
fi
exec 9> "$APP_DIR/.deploy.lock"
flock -n 9 || { echo "另一个部署命令正在执行，请稍后重试。" >&2; exit 1; }

case "$ACTION" in
    start) start ;;
    stop) stop ;;
    restart) stop; start ;;
    status)
        if is_running; then echo "程序运行中，PID=$PID";
        else echo "程序未运行。"; exit 1; fi
        ;;
esac
