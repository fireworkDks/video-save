#!/data/data/com.termux/files/usr/bin/bash
set -eu
cd -- "$(dirname -- "$0")"
if ! command -v python >/dev/null 2>&1; then
  printf '\n请先在 Termux 中执行：pkg update && pkg install python\n'
  exit 1
fi
if [ ! -d "$HOME/storage/downloads" ]; then
  printf '\n尚未开通共享存储权限。请执行 termux-setup-storage 并允许访问，再重新启动。\n'
  exit 1
fi
if ! command -v node >/dev/null 2>&1 || ! command -v chromium >/dev/null 2>&1 || [ ! -d node_modules/playwright-core ]; then
  printf '\n自动浏览器引擎尚未安装，请先执行：\n'
  printf 'pkg install nodejs x11-repo\npkg install chromium\nnpm install --ignore-scripts\n'
  printf '当前仍可启动，但部分视频只能使用手动浏览器辅助。\n\n'
fi
if command -v termux-wake-lock >/dev/null 2>&1; then
  termux-wake-lock || true
fi
trap 'command -v termux-wake-unlock >/dev/null 2>&1 && termux-wake-unlock || true' EXIT
python server.py "$@"
