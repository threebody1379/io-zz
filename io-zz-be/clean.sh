#!/usr/bin/env bash
# 只清理后端（本目录）的日志与 Maven 构建产物，不触碰前端。
#
# 用法：
#   ./clean.sh                 # 清理 target/、.flattened-pom.xml 与全部日志
#   ./clean.sh --logs-only     # 只清理日志
#   ./clean.sh --build-only    # 只清理构建产物
#   ./clean.sh -n              # 预演，只列出待清理项，不实际删除
#   ./clean.sh -h              # 显示帮助
#
# 清理前建议先停止运行中的服务：./run-modules.sh stop
# 兼容 macOS 自带 bash 3.2。

set -uo pipefail

BE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

DRY_RUN=0
CLEAN_LOGS=1
CLEAN_BUILD=1
TOTAL_DIRS=0
TOTAL_FILES=0

usage() {
  echo "用法:"
  echo "  $0 [选项]"
  echo
  echo "选项:"
  echo "  -n, --dry-run     预演，只列出将清理的内容"
  echo "      --logs-only   只清理日志"
  echo "      --build-only  只清理构建产物"
  echo "  -h, --help        显示本帮助"
  echo
  echo "示例:"
  echo "  $0                 # 清理后端构建产物与日志"
  echo "  $0 -n              # 看看会清理什么"
  exit 1
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    -n|--dry-run)    DRY_RUN=1; shift ;;
    --logs-only)     CLEAN_LOGS=1; CLEAN_BUILD=0; shift ;;
    --build-only)    CLEAN_BUILD=1; CLEAN_LOGS=0; shift ;;
    -h|--help)       usage ;;
    *)               echo "未知选项: $1"; echo; usage ;;
  esac
done

remove_dirs() {
  local name="$1" label="$2" path count=0
  shift 2
  while IFS= read -r -d '' path; do
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$BE_DIR/}"
    else
      rm -rf -- "$path"
    fi
  done < <(find "$@" -type d -name .git -prune -o \
             -type d -name "$name" -prune -print0 2>/dev/null)
  printf '  %-24s %3d 个目录\n' "$label" "$count"
  TOTAL_DIRS=$((TOTAL_DIRS + count))
}

remove_files() {
  local name="$1" label="$2" path count=0
  shift 2
  while IFS= read -r -d '' path; do
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$BE_DIR/}"
    else
      rm -f -- "$path"
    fi
  done < <(find "$@" -type d -name .git -prune -o \
             -type f -name "$name" -print0 2>/dev/null)
  printf '  %-24s %3d 个文件\n' "$label" "$count"
  TOTAL_FILES=$((TOTAL_FILES + count))
}

# PID 文件仅在对应进程已退出时清理，避免服务仍在运行时丢失停止依据
remove_pid_files() {
  local path pid count=0 skipped=0
  while IFS= read -r -d '' path; do
    pid="$(cat "$path" 2>/dev/null)"
    if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
      skipped=$((skipped + 1))
      printf '  · 跳过 %s（进程 %s 仍在运行）\n' "${path#$BE_DIR/}" "$pid"
      continue
    fi
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$BE_DIR/}"
    else
      rm -f -- "$path"
    fi
  done < <(find "$BE_DIR" -type f -name '*.pid' -print0 2>/dev/null)
  printf '  %-24s %3d 个文件（跳过 %d 个运行中的服务）\n' '*.pid' "$count" "$skipped"
  TOTAL_FILES=$((TOTAL_FILES + count))
}

echo "后端目录: $BE_DIR"
[ "$DRY_RUN" -eq 1 ] && echo "模式: 预演（不实际删除）"

if [ "$CLEAN_LOGS" -eq 1 ]; then
  echo
  echo "== 日志 =="
  remove_dirs 'logs' 'log 目录/' "$BE_DIR"
  remove_dirs 'LOG_PATH_IS_UNDEFINED' '未定义日志路径/' "$BE_DIR"
  remove_files '*.log' '*.log' "$BE_DIR"
  remove_pid_files
fi

if [ "$CLEAN_BUILD" -eq 1 ]; then
  echo
  echo "== 构建产物 =="
  remove_dirs 'target' 'target/' "$BE_DIR"
  remove_files '.flattened-pom.xml' '.flattened-pom.xml' "$BE_DIR"
fi

echo
if [ "$DRY_RUN" -eq 1 ]; then
  echo "预演完成：将删除 $TOTAL_DIRS 个目录、$TOTAL_FILES 个文件（未实际删除）"
else
  echo "清理完成：已删除 $TOTAL_DIRS 个目录、$TOTAL_FILES 个文件"
fi
