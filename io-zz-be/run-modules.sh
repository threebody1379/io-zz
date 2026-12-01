#!/usr/bin/env bash
# 启动 / 停止指定后端模块，各模块从对应 server/target 下的 jar 启动，JVM 最大堆 256m。
#
# 用法（参数以空格分隔）：
#   启动: ./run-modules.sh iam infra flow agent
#   启动: ./run-modules.sh flow
#   停止: ./run-modules.sh stop iam infra flow agent
#   停止: ./run-modules.sh stop
#   状态: ./run-modules.sh status
#   状态: ./run-modules.sh status iam infra flow
#
# 可选模块：iam / infra / agent / flow / ecs / report / ticket / mdm / wms / member / sns（stop / status 不带模块则处理全部模块）
# 启动后以 nohup 后台运行，日志写入 */server/nohup-<mod>.log，PID 写入 */server/<mod>.pid。
#
# 说明：为兼容 macOS 自带 bash 3.2，不使用关联数组（declare -A），改用 case 映射。

set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

MAX_HEAP="256m"

# 模块 -> 目录（含 server）：固定格式 zz-server-<mod>/server
module_dir() {
  echo "zz-server-$1/server"
}

# 模块 -> jar 名称前缀（artifactId）：固定格式 zz-<mod>-server
module_jar() {
  echo "zz-$1-server"
}

# 模块 -> JVM 最大堆：默认 256m，SNS 收发文件需解码 base64/byte[]，调大避免 OOM
module_heap() {
  case "$1" in
    sns) echo "768m" ;;
    *)   echo "$MAX_HEAP" ;;
  esac
}

# 全部模块（stop 不带参数时）：扫描 zz-server-*/server 目录动态发现
all_modules() {
  local d mod
  for d in "$ROOT_DIR"/zz-server-*/server; do
    [ -d "$d" ] || continue
    mod="$(basename "$(dirname "$d")")"   # zz-server-xxx
    mod="${mod#zz-server-}"              # xxx
    [ -n "$mod" ] && echo "$mod"
  done
}

usage() {
  echo "用法:"
  echo "  启动: $0 [iam|infra|agent ...]"
  echo "  停止: $0 stop [iam|infra|agent ...]   (不带模块则停止全部)"
  echo "  状态: $0 status [iam|infra|agent ...] (不带模块则查看全部)"
  exit 1
}

find_jar() {
  local dir="$1" jar_prefix="$2"
  ls -1 "$ROOT_DIR/$dir/target"/"$jar_prefix"-*.jar 2>/dev/null \
    | grep -v -E '\.(original|sources|javadoc)\.jar$' \
    | head -n 1 || true
}

start_module() {
  local mod="$1"
  local dir jar_prefix jar_file log_file pid_file heap
  dir="$(module_dir "$mod")"
  jar_prefix="$(module_jar "$mod")"
  heap="$(module_heap "$mod")"
  if [ ! -d "$ROOT_DIR/$dir" ]; then
    echo "跳过未知模块: $mod （目录 $dir 不存在）"
    return
  fi

  jar_file="$(find_jar "$dir" "$jar_prefix")"
  if [ -z "$jar_file" ] || [ ! -f "$jar_file" ]; then
    echo "$mod 未找到 jar，开始构建: mvn -pl $dir -am package -DskipTests"
    ( cd "$ROOT_DIR" && mvn -pl "$dir" -am package -DskipTests )
    local build_rc=$?
    if [ "$build_rc" -ne 0 ]; then
      echo "$mod 构建失败 (rc=$build_rc)，跳过"
      return
    fi
    jar_file="$(find_jar "$dir" "$jar_prefix")"
    if [ -z "$jar_file" ] || [ ! -f "$jar_file" ]; then
      echo "$mod 构建后仍未找到 jar，跳过"
      return
    fi
  fi

  log_file="$ROOT_DIR/$dir/nohup-$mod.log"
  pid_file="$ROOT_DIR/$dir/$mod.pid"
  # 若已有同模块在跑，先跳过，避免重复启动
  if [ -f "$pid_file" ] && kill -0 "$(cat "$pid_file" 2>/dev/null)" 2>/dev/null; then
    echo "$mod 已在运行 (pid=$(cat "$pid_file"))，跳过"
    return
  fi

  echo "启动 $mod -> java -Xmx$heap -jar $(basename "$jar_file")"
  # shellcheck disable=SC2312
  nohup java -Xmx"$heap" -jar "$jar_file" > "$log_file" 2>&1 &
  local pid=$!
  echo "$pid" > "$pid_file"
  echo "  pid=$pid  日志=$log_file"
}

stop_module() {
  local mod="$1"
  local dir jar_prefix jar_file pid_file pid stopped
  dir="$(module_dir "$mod")"
  jar_prefix="$(module_jar "$mod")"
  if [ ! -d "$ROOT_DIR/$dir" ]; then
    echo "跳过未知模块: $mod （目录 $dir 不存在）"
    return
  fi

  pid_file="$ROOT_DIR/$dir/$mod.pid"
  stopped=0
  if [ -f "$pid_file" ]; then
    pid="$(cat "$pid_file" 2>/dev/null)"
    if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null && echo "已停止 $mod (pid=$pid)"
      stopped=1
    fi
    rm -f "$pid_file"
  fi

  # 兜底：pid 文件缺失或进程已换 pid 时，按 jar 路径匹配进程
  if [ "$stopped" -eq 0 ]; then
    jar_file="$(find_jar "$dir" "$jar_prefix")"
    if [ -n "$jar_file" ] && pkill -f "$jar_file" 2>/dev/null; then
      echo "已停止 $mod (按 jar 匹配)"
      stopped=1
    fi
  fi

  if [ "$stopped" -eq 0 ]; then
    echo "$mod 未运行"
  fi
}

# 状态：优先看 pid 文件，兜底按 jar 路径匹配进程
status_module() {
  local mod="$1"
  local dir jar_prefix jar_file pid_file pid
  dir="$(module_dir "$mod")"
  jar_prefix="$(module_jar "$mod")"
  if [ ! -d "$ROOT_DIR/$dir" ]; then
    printf '%-8s %s\n' "$mod" "未知模块（目录 $dir 不存在）"
    return
  fi

  pid=""
  pid_file="$ROOT_DIR/$dir/$mod.pid"
  if [ -f "$pid_file" ]; then
    pid="$(cat "$pid_file" 2>/dev/null)"
    if [ -n "$pid" ] && ! kill -0 "$pid" 2>/dev/null; then
      pid=""   # pid 文件残留，进程已退出
    fi
  fi

  # 兜底：pid 文件缺失或进程已换 pid 时，按 jar 路径匹配进程
  if [ -z "$pid" ]; then
    jar_file="$(find_jar "$dir" "$jar_prefix")"
    if [ -n "$jar_file" ]; then
      pid="$(pgrep -f "$jar_file" 2>/dev/null | head -n 1 || true)"
    fi
  fi

  if [ -n "$pid" ]; then
    local port
    port="$(lsof -Pan -p "$pid" -iTCP -sTCP:LISTEN 2>/dev/null \
      | awk 'NR>1 {sub(/.*:/, "", $9); print $9}' | sort -u | paste -sd, - 2>/dev/null)"
    printf '%-8s %-10s pid=%-8s %s\n' "$mod" "运行中" "$pid" "端口=${port:-未知}"
  else
    printf '%-8s %s\n' "$mod" "未运行"
  fi
}

if [ "$#" -eq 0 ]; then
  usage
fi

ACTION="start"
if [ "$1" = "stop" ]; then
  ACTION="stop"
  shift
elif [ "$1" = "status" ]; then
  ACTION="status"
  shift
fi

# stop / status 不带模块 -> 处理全部模块
if [ "$#" -eq 0 ] && { [ "$ACTION" = "stop" ] || [ "$ACTION" = "status" ]; }; then
  set -- $(all_modules)
fi

if [ "$ACTION" = "status" ]; then
  for mod in "$@"; do
    status_module "$mod"
  done
elif [ "$ACTION" = "stop" ]; then
  for mod in "$@"; do
    stop_module "$mod"
  done
else
  for mod in "$@"; do
    start_module "$mod"
  done
fi
