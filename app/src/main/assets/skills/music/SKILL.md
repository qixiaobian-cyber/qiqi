---
name: music
description: 按歌名找歌并交给手机播放。用于用户说"放一首X"、"搜歌"、"来点歌"、"听歌"、"找音频"、"stop 音乐"、"关音乐"、"停下播放"等场景。走 B 站音源（唯一能完整走通的通道），下载后转 mp3 放进 attachments，由用户自己点播放条，不使用系统音频会话。不用于网易云/QQ音乐的账号登录或会员内容获取。
version: 1.1.0
---

# 音乐（B站音源）

按歌名找音频，转成 mp3，把文件交给用户。**不替用户开系统播放器。**

## 铁律

1. **只给文件，不起播放会话。** 输出 mp3 的 `![名](minis://attachments/xxx.mp3)`，让用户点它的播放条。
   - `android-player play` 会与聊天内嵌播放条**同时响**，用户按暂停也停不掉，别用。
   - 用户明确要求"关掉/停下"时，才执行 `python3 music.py stop`。
2. **不做账号登录。** 网易云、QQ 音乐、酷我都不登录、不取 cookie、不绕会员限制。用户要求时直说不做，并给替代方案。
3. **只走 B 站。** 其余音源实测全部不通，别再浪费轮次重试（见 `references/sources.md`）。

## 运行环境（2026-10 实测，务必按此走）

**系统 shell 不能跑这个脚本**：`/system/bin/sh` 里没有 `python3`，`/var/minis` 也不存在，别在本机 shell 里试。

**沙箱才是执行环境**（`sandbox_run`）。沙箱是 Alpine + proot，且**不共享工作区**，映射关系是：

| 沙箱内 | 手机侧真实路径 |
|---|---|
| `/root` | `/data/data/com.qiqi.agent/files/sandbox/home` |
| `/tmp` | `/data/data/com.qiqi.agent/files/sandbox/rootfs/tmp` |

所以文件流转靠**手机侧路径**拷贝：

```bash
# 沙箱里：脚本与输出都放在 /root
cp /data/data/com.qiqi.agent/files/skills/music/scripts/music.py /data/data/com.qiqi.agent/files/sandbox/home/
# 沙箱里跑：python3 music.py search "歌名"
# 手机 shell 里：把产物拷进附件目录
cp /data/data/com.qiqi.agent/files/sandbox/home/out/xxx.mp3 \
   /data/data/com.qiqi.agent/files/workspace/attachments/
```

脚本里 `OUT_DIR` 需指向 `/root/out`（沙箱内），目录会自动创建。

### 依赖（沙箱重置后要重装，按顺序）

```bash
curl -sS -o /root/get-pip.py https://bootstrap.pypa.io/get-pip.py
python3 /root/get-pip.py --break-system-packages -q
python3 -m pip install -q --break-system-packages yt_dlp

# ffmpeg：沙箱无 apk 权限，alpine 包还缺一堆 libva/zmq 依赖，别试。
# 直接取静态编译版（imageio-ffmpeg 轮子里那个）：
python3 -m pip download -q -d /tmp/ifm --no-deps \
  --platform manylinux2014_aarch64 --python-version 3.12 \
  --only-binary=:all: imageio-ffmpeg
cd /tmp/ifm && python3 -c "
import zipfile,os
z=zipfile.ZipFile('imageio_ffmpeg-0.7.0-py3-none-manylinux2014_aarch64.whl')
n=[x for x in z.namelist() if x.endswith('ffmpeg-linux-aarch64-v7.0.2')][0]
open('/root/bin/ffmpeg','wb').write(z.read(n))"
chmod +x /root/bin/ffmpeg && export PATH=/root/bin:$PATH
```

- `apk add` 在沙箱里报 `Permission denied`，别走包管理器。
- `johnvansickle.com` 直链下载极慢（3 分钟 400KB），别等。
- 网络：`pypi.org`、`dl-cdn.alpinelinux.org` 通；`cdn.jsdelivr.net` 不通。

## 用法

```bash
# 1. 搜（返回 bvid + 时长 + 播放量 + UP + 标题）
python3 music.py search "病名为爱"

# 2. 下载转 mp3（--p 选分P，--name 定文件名，可省）
python3 music.py get BV1Hx411V7n9 --name bingmingweiai

# 3. 停止所有播放会话（仅用户要求时）
python3 music.py stop

# 4. 查看当前音频会话
python3 music.py list
```

## 工作流

1. `sandbox_run` 里 `search` 搜歌名，从结果里挑 **官方/知名 UP 的投稿**（三无Marblue、まふまふ、鏡音リン 这类）。别挑歌单、循环合集（时长 30 分钟以上的多半是串烧）。
2. 同名多版本时，把 2-3 个候选摆给用户挑，不要自作主张。
3. `get` 下载。脚本会先探标题时长，再下最佳音轨转 mp3（`--audio-quality 3`）。
4. 用手机 shell 把 mp3 从沙箱 `/root/out` 拷到 `workspace/attachments/`。
5. **把 `![标题](minis://attachments/xxx.mp3)` 原样贴进回复**，说明时长和大小。
6. 提醒用户自己点播放条。不要追加"我帮你放起来了"这类话。

## 常见错误

- `搜索失败: B站返回了风控页面` → 脚本已带首页 cookie；仍失败就等几秒重试，或换个关键词。
- `下载失败` → 多半是 B 站要登录的受限视频。换一个 bvid，别强求。
- 文件已存在会跳过下载 → 脚本已自动删除旧文件，无需手动处理。
- 长音频（>10 分钟）下载与转码较慢，提前告诉用户。
- 附件目录不存在 → 先在手机 shell 里 `mkdir -p /data/data/com.qiqi.agent/files/workspace/attachments`。

## 环境依赖

- 沙箱内 `python3` + `yt_dlp`（pip 装，见上）
- 沙箱内 `/root/bin/ffmpeg`（imageio-ffmpeg 静态版）
- `curl`（搜 B 站接口用，需带 UA + Referer + 首页 cookie）

详见 `references/sources.md` 各音源实测结论。
