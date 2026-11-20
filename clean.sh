#!/usr/bin/env bash
# 清理 monorepo 内的日志与构建产物。
#
# 用法：
#   ./clean.sh                 # 清理后端 target/、前端 dist/.turbo 等构建产物 + 日志
#   ./clean.sh --deps          # 额外清理前端 node_modules / .pnpm-store（默认保留）
#   ./clean.sh --logs-only     # 只清理日志
#   ./clean.sh --build-only    # 只清理构建产物
#   ./clean.sh -n              # 预演，只列出待清理项，不实际删除
#   ./clean.sh -h              # 显示帮助
#
# 清理前建议先停止运行中的后端服务：io-zz-be/run-modules.sh stop
# 为兼容 macOS 自带 bash 3.2，不使用关联数组与 bash 4+ 特性。

set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BE_DIR="$ROOT_DIR/io-zz-be"
FE_DIR="$ROOT_DIR/io-zz-fe"

DRY_RUN=0
CLEAN_DEPS=0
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
  echo "      --deps        额外清理前端 node_modules / .pnpm-store"
  echo "      --logs-only   只清理日志"
  echo "      --build-only  只清理构建产物"
  echo "  -h, --help        显示本帮助"
  echo
  echo "示例:"
  echo "  $0                 # 清理构建产物与日志（保留 node_modules）"
  echo "  $0 -n              # 看看会清理什么"
  echo "  $0 --deps          # 连前端依赖一起清理，之后需 pnpm install"
  exit 1
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    -n|--dry-run)    DRY_RUN=1; shift ;;
    --deps)          CLEAN_DEPS=1; shift ;;
    --logs-only)     CLEAN_LOGS=1; CLEAN_BUILD=0; shift ;;
    --build-only)    CLEAN_BUILD=1; CLEAN_LOGS=0; shift ;;
    -h|--help)       usage ;;
    *)               echo "未知选项: $1"; echo; usage ;;
  esac
done

# 删除匹配的目录（跳过 node_modules 与 .git，避免遍历海量小文件）
remove_dirs() {
  local name="$1" label="$2" path count=0
  shift 2
  while IFS= read -r -d '' path; do
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$ROOT_DIR/}"
    else
      rm -rf -- "$path"
    fi
  done < <(find "$@" \( -type d -name node_modules -o -type d -name .git \) -prune -o \
             -type d -name "$name" -prune -print0 2>/dev/null)
  printf '  %-24s %3d 个目录\n' "$label" "$count"
  TOTAL_DIRS=$((TOTAL_DIRS + count))
}

# 删除匹配的文件（同样跳过 node_modules 与 .git）
remove_files() {
  local name="$1" label="$2" path count=0
  shift 2
  while IFS= read -r -d '' path; do
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$ROOT_DIR/}"
    else
      rm -f -- "$path"
    fi
  done < <(find "$@" \( -type d -name node_modules -o -type d -name .git \) -prune -o \
             -type f -name "$name" -print0 2>/dev/null)
  printf '  %-24s %3d 个文件\n' "$label" "$count"
  TOTAL_FILES=$((TOTAL_FILES + count))
}

# 前端依赖单独处理：node_modules 本身就是删除目标，不能再被 prune 掉
remove_node_modules() {
  local path count=0
  while IFS= read -r -d '' path; do
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$ROOT_DIR/}"
    else
      rm -rf -- "$path"
    fi
  done < <(find "$FE_DIR" -type d -name .git -prune -o \
             -type d -name node_modules -prune -print0 2>/dev/null)
  printf '  %-24s %3d 个目录\n' 'node_modules/' "$count"
  TOTAL_DIRS=$((TOTAL_DIRS + count))
}

# PID 文件仅在对应进程已退出时清理，避免服务仍在运行时丢失停止依据
remove_pid_files() {
  local path pid count=0 skipped=0
  while IFS= read -r -d '' path; do
    pid="$(cat "$path" 2>/dev/null)"
    if [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null; then
      skipped=$((skipped + 1))
      printf '  · 跳过 %s（进程 %s 仍在运行）\n' "${path#$ROOT_DIR/}" "$pid"
      continue
    fi
    count=$((count + 1))
    if [ "$DRY_RUN" -eq 1 ]; then
      printf '  · %s\n' "${path#$ROOT_DIR/}"
    else
      rm -f -- "$path"
    fi
  done < <(find "$BE_DIR" -type f -name '*.pid' -print0 2>/dev/null)
  printf '  %-24s %3d 个文件（跳过 %d 个运行中的服务）\n' '*.pid' "$count" "$skipped"
  TOTAL_FILES=$((TOTAL_FILES + count))
}

echo "仓库: $ROOT_DIR"
[ "$DRY_RUN" -eq 1 ] && echo "模式: 预演（不实际删除）"

if [ "$CLEAN_LOGS" -eq 1 ]; then
  echo
  echo "== 日志 =="
  remove_dirs 'logs' 'log 目录/' "$ROOT_DIR"
  remove_dirs 'LOG_PATH_IS_UNDEFINED' '未定义日志路径/' "$BE_DIR"
  remove_files '*.log' '*.log' "$ROOT_DIR"
  remove_pid_files
fi

if [ "$CLEAN_BUILD" -eq 1 ]; then
  echo
  echo "== 后端构建产物 =="
  remove_dirs 'target' 'target/' "$BE_DIR"
  remove_files '.flattened-pom.xml' '.flattened-pom.xml' "$BE_DIR"

  echo
  echo "== 前端构建产物 =="
  for name in dist dist-ssr .turbo .vite .cache .output .nitro coverage dev-dist .temp; do
    remove_dirs "$name" "$name/" "$FE_DIR"
  done
  remove_files '*.tsbuildinfo' '*.tsbuildinfo' "$FE_DIR"
  remove_files '.eslintcache' '.eslintcache' "$FE_DIR"
  remove_files '.stylelintcache' '.stylelintcache' "$FE_DIR"
fi

if [ "$CLEAN_DEPS" -eq 1 ]; then
  echo
  echo "== 前端依赖（--deps） =="
  remove_node_modules
  remove_dirs '.pnpm-store' '.pnpm-store/' "$FE_DIR"
fi

echo
if [ "$DRY_RUN" -eq 1 ]; then
  echo "预演完成：将删除 $TOTAL_DIRS 个目录、$TOTAL_FILES 个文件（未实际删除）"
else
  echo "清理完成：已删除 $TOTAL_DIRS 个目录、$TOTAL_FILES 个文件"
fi

if [ "$CLEAN_DEPS" -eq 1 ] && [ "$DRY_RUN" -eq 0 ]; then
  echo "依赖已清理，重新启动前端前请执行: cd io-zz-fe && pnpm install"
elif [ "$CLEAN_DEPS" -eq 0 ] && [ "$CLEAN_BUILD" -eq 1 ]; then
  echo "提示：node_modules 默认保留，如需一并清理请加 --deps"
fi
