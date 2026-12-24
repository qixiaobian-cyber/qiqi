---
name: music
description: 按歌名找歌并交给手机播放。用于用户说"放一首X"、"搜歌"、"来点歌"、"听歌"、"找音频"、"stop 音乐"、"关音乐"、"停下播放"等场景。走 B 站音源，下载后转 mp3 放进 workspace/attachments，由用户点聊天里的播放条。
version: 2.0.0
---

# 音乐（B 站音源）

按歌名搜索 B 站视频，把音频转成 mp3 直接写进应用的 `/workspace/attachments`，在回复里贴出音频标记交给用户点播。

## 运行环境

- 手机系统 shell 没有 python3，不要用 `shell` 工具跑 `music.py`。
- 用 `sandbox_run` 执行。沙箱内：
  - `/root` 是沙箱自己的 home，**已自动放好** `/root/music.py` 和 `/root/music-setup.sh`，不要再去 `cp /data/data/...`。
  - `/workspace` 挂载的就是手机侧应用工作区。脚本输出默认写入 `/workspace/attachments`，不需要沙箱访问 `/data/data`，也不需要手机侧二次拷贝。
- 依赖安装只需执行一次（应用重置环境后重跑即可）：

```bash
sandbox_run: sh /root/music-setup.sh
```

安装脚本会检查并补齐 `yt_dlp` 与 `imageio-ffmpeg`，成功输出 `MUSIC_READY`。它是幂等的：已经装好时会快速结束。
**不要**再自己执行 `ls /root`、`which python3`、`apk add`、`pip download`、手工找 ffmpeg 等探测/安装步骤；如果脚本失败，把错误原样告诉用户并停止，最多重试一次。

## 用法（全部在 sandbox_run 里）

```bash
# 搜索：输出编号、bvid、时长、UP、标题
python3 /root/music.py search "病名为爱"

# 下载并转 mp3：--name 可省
python3 /root/music.py get BV1Hx411V7n9 --name bingmingweiai

# 仅用户明确要求停止播放时
python3 /root/music.py stop
```

## 工作流

1. 如果本次沙箱会话里没装过依赖，先跑一次 `sh /root/music-setup.sh`。
2. `search` 后从结果选官方/知名 UP 的单个视频，避开歌单和 30 分钟以上合集。同名多版本时给用户 2-3 个候选。
3. `get <bvid>`。成功后会直接生成 `/workspace/attachments/<文件名>.mp3`，并输出对应的 `![标题](minis://attachments/xxx.mp3)`。
4. 把该 Markdown 音频标记放进回复，告诉用户时长和大小，让用户点击聊天里的播放条。
5. 不调用 `android-player`，不另起系统播放器。

## 常见问题

- 搜索失败/风控：脚本已自动获取 B 站首页 Cookie；仍失败就等几秒换关键词，不要循环重试。
- 下载失败：多为需要登录/付费的受限视频，换一个 bvid 即可。
- 长音频超过 10 分钟：转码慢，提前告诉用户。
- `sh /root/music-setup.sh` 报网络失败：直接告诉用户 setup 的报错，不要再尝试其它安装路线。
- 只要下载成功，产物已自动出现在工作区 attachments，不要再检查 `/data/data` 路径。