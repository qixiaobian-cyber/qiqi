#!/bin/sh
# 幂等的音乐技能依赖安装脚本：由应用启动时放到沙箱 /root/music-setup.sh。
set -u

PY=""
if command -v python3 >/dev/null 2>&1; then
  PY="python3"
else
  echo "MUSIC_SETUP_FAIL: 沙箱里找不到 python3，无法安装音乐依赖" >&2
  exit 1
fi

if "$PY" -c "import yt_dlp, imageio_ffmpeg; imageio_ffmpeg.get_ffmpeg_exe()" >/dev/null 2>&1; then
  echo "MUSIC_READY"
  exit 0
fi

if ! "$PY" -m pip --version >/dev/null 2>&1; then
  echo "Music setup: 安装 pip..."
  if command -v curl >/dev/null 2>&1; then
    curl -fsSL --max-time 90 https://bootstrap.pypa.io/get-pip.py -o /root/get-pip.py || {
      echo "MUSIC_SETUP_FAIL: 下载 get-pip.py 失败" >&2
      exit 2
    }
  elif command -v wget >/dev/null 2>&1; then
    wget -q -T 90 -O /root/get-pip.py https://bootstrap.pypa.io/get-pip.py || {
      echo "MUSIC_SETUP_FAIL: 下载 get-pip.py 失败" >&2
      exit 2
    }
  else
    echo "MUSIC_SETUP_FAIL: 沙箱缺少 curl/wget，无法下载 pip" >&2
    exit 2
  fi
  "$PY" /root/get-pip.py --break-system-packages -q || {
    echo "MUSIC_SETUP_FAIL: 安装 pip 失败" >&2
    exit 3
  }
fi

echo "Music setup: 安装 yt_dlp 与 imageio-ffmpeg..."
"$PY" -m pip install -q --disable-pip-version-check --break-system-packages yt_dlp imageio-ffmpeg || {
  echo "MUSIC_SETUP_FAIL: pip 安装 yt_dlp/imageio-ffmpeg 失败" >&2
  exit 4
}

FF=$("$PY" -c "import yt_dlp, imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())" 2>&1)
if [ $? -ne 0 ]; then
  echo "MUSIC_SETUP_FAIL: 依赖安装后仍无法加载 ffmpeg: $FF" >&2
  exit 5
fi
if [ ! -x "$FF" ]; then
  echo "MUSIC_SETUP_FAIL: ffmpeg 不可执行: $FF" >&2
  exit 6
fi
echo "MUSIC_READY ffmpeg=$FF"
exit 0