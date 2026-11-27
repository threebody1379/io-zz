#!/usr/bin/env bash
# 快速重新构建一个或多个后端模块，构建完成后可直接在 IDEA 里 Run 对应启动类。
#
# 用法（参数以空格分隔）：
#   全量: ./build-modules.sh                       # 构建全部模块
#   指定: ./build-modules.sh iam infra              # 只构建 iam / infra（含其上游依赖）
#   选项: ./build-modules.sh -c iam                 # 先 clean 再构建（干净重建）
#   选项: ./build-modules.sh -o iam                 # 离线构建（依赖已在本地仓库时最快）
#   选项: ./build-modules.sh -t iam                 # 执行测试（默认跳过）
#   选项: ./build-modules.sh -j iam                 # 并行构建（-T 1C）
#   帮助: ./build-modules.sh -h
#
# 可选模块：iam / infra / flow / agent / ecs / report / ticket / mdm / wms / member / sns / gateway
#
# 相比 run-modules.sh（后台起 jar），本脚本只负责“把代码编译到 target/classes 并 install 到本地仓库”，
# 不启动进程，也不清理日志/PID。目的是让 IDEA 的 Run Application 直接跑得起来：
#   - 用 install 而非 package：把本模块及其全部上游（zz-dependencies / zz-support-libs / api）装进 ~/.m2，
#     IDEA 解析跨模块依赖时不会拿到旧 jar；
#   - 用 -am：上游模块一并增量编译，避免“改了公共库但业务模块还是旧代码”；
#   - 多模块合成一条 mvn 命令：公共上游只构建一次，比逐个模块跑快得多。
#
# 说明：为兼容 macOS 自带 bash 3.2，不使用关联数组（declare -A），改用 case 映射。

set -uo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

CLEAN=0
OFFLINE=0
TESTS=0
PARALLEL=""
MODULES=()

usage() {
  echo "用法:"
  echo "  $0 [选项] [模块 ...]"
  echo
  echo "  不带模块则构建全部: iam infra flow agent gateway"
  echo
  echo "选项:"
  echo "  -c, --clean       构建前先执行 mvn clean（干净重建）"
  echo "  -o, --offline     离线构建（-o，不联网；依赖缺失时会失败）"
  echo "  -t, --with-tests  执行测试（默认 -DskipTests）"
  echo "  -j, --parallel    并行构建（-T 1C）"
  echo "  -h, --help        显示本帮助"
  echo
  echo "示例:"
  echo "  $0 iam                 # 快速重建IAM"
  echo "  $0 -c iam infra        # 干净重建 iam + infra"
  echo "  $0 -o agent           # 离线快速重建 agent"
  exit 1
}

# 模块 -> 目录（gateway 无 server 层）
module_dir() {
  case "$1" in
    gateway) echo "zz-gateway" ;;
    *)       echo "zz-server-$1/server" ;;
  esac
}

# 模块 -> 启动类全限定名（供 IDEA Run Application 使用）
module_main() {
  case "$1" in
    iam)      echo "io.zz.iam.IoIamApplication" ;;
    infra)   echo "io.zz.infra.IoInfraApplication" ;;
    flow)    echo "io.zz.flow.IoFlowApplication" ;;
    agent)   echo "io.zz.agent.IoAgentApplication" ;;
    ecs)     echo "io.zz.ecs.IoEcsApplication" ;;
    ticket)  echo "io.zz.ticket.IoTicketApplication" ;;
    report)  echo "io.zz.report.IoReportApplication" ;;
    member)  echo "io.zz.member.IoMemberApplication" ;;
    sns)     echo "io.zz.sns.IoSnsApplication" ;;
    gateway) echo "io.zz.gateway.IoGatewayApplication" ;;
    *)       echo "" ;;
  esac
}

# 全部模块：扫描 zz-server-*/server 动态发现，再补上门禁目录
all_modules() {
  local d mod
  for d in "$ROOT_DIR"/zz-server-*/server; do
    [ -d "$d" ] || continue
    mod="$(basename "$(dirname "$d")")"   # zz-server-xxx
    mod="${mod#zz-server-}"               # xxx
    [ -n "$mod" ] && echo "$mod"
  done
  [ -d "$ROOT_DIR/zz-gateway" ] && echo "gateway"
}

while [ "$#" -gt 0 ]; do
  case "$1" in
    -c|--clean)       CLEAN=1; shift ;;
    -o|--offline)     OFFLINE=1; shift ;;
    -t|--with-tests)  TESTS=1; shift ;;
    -j|--parallel)    PARALLEL="1C"; shift ;;
    -h|--help)        usage ;;
    -*)               echo "未知选项: $1"; echo; usage ;;
    *)                MODULES+=("$1"); shift ;;
  esac
done

if [ "${#MODULES[@]}" -eq 0 ]; then
  # shellcheck disable=SC2207
  MODULES=($(all_modules))
fi

if [ "${#MODULES[@]}" -eq 0 ]; then
  echo "未发现任何模块，确认脚本位于 io-zz-be 根目录下"
  exit 1
fi

# 校验模块并拼出 -pl 参数（多模块合成一条命令，公共上游只构建一次）
PL=""
for mod in "${MODULES[@]}"; do
  dir="$(module_dir "$mod")"
  if [ -z "$(module_main "$mod")" ] || [ ! -d "$ROOT_DIR/$dir" ]; then
    echo "未知模块: ${mod}（目录 ${dir} 不存在）"
    usage
  fi
  PL="${PL:+$PL,}$dir"
done

command -v mvn >/dev/null 2>&1 || { echo "未找到 mvn，请先安装 Maven 3.9+ 并配置 PATH"; exit 1; }

MVN=(mvn)
[ "$OFFLINE" = 1 ] && MVN+=(-o)
[ "$CLEAN" = 1 ] && MVN+=(clean)
MVN+=(-pl "$PL" -am install)
[ "$PARALLEL" = "1C" ] && MVN+=(-T 1C)
[ "$TESTS" = 0 ] && MVN+=(-DskipTests)

echo "模块 : ${MODULES[*]}"
echo "命令 : (cd $(basename "$ROOT_DIR") && ${MVN[*]})"
echo

SECONDS=0
( cd "$ROOT_DIR" && "${MVN[@]}" )
rc=$?
elapsed=$SECONDS

echo
if [ "$rc" -ne 0 ]; then
  echo "构建失败 (rc=$rc, ${elapsed}s)"
  exit "$rc"
fi

# 复核启动类是否已编译到 target/classes，确保 IDEA 能直接 Run
echo "构建成功 (${elapsed}s)，可启动："
for mod in "${MODULES[@]}"; do
  dir="$(module_dir "$mod")"
  main="$(module_main "$mod")"
  cls="$ROOT_DIR/$dir/target/classes/$(echo "$main" | tr '.' '/').class"
  if [ ! -f "$cls" ]; then
    printf '  %-8s %-40s %s\n' "$mod" "$main" "⚠ 未找到已编译 class，请在 IDEA 中 Reload Maven Project"
  else
    printf '  %-8s %s\n' "$mod" "$main"
  fi
done
echo
echo "提示：IDEA Run Configuration 的 Active profiles 填 local（或 Program arguments 加 --spring.profiles.active=local）"
