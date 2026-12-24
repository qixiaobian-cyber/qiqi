#!/usr/bin/env python3
"""音乐抓取 —— B站音源搜索 / 下载转 mp3 / 播放控制。

在 Alpine 沙箱里跑（系统 shell 没有 python3）。产物默认落 /root/out，
再从手机侧 /data/data/com.qiqi.agent/files/sandbox/home/out 拷到
/data/data/com.qiqi.agent/files/workspace/attachments。

用法:
  python3 music.py search "病名为爱"
  python3 music.py get BV1hx411x75B --p 1 --name bingmingweiai
  python3 music.py stop
  python3 music.py list
"""
import argparse
import http.cookiejar
import json
import os
import re
import shutil
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
# 沙箱内输出目录；应用把 /workspace 挂到手机侧工作区，产物直接成为聊天附件
OUT_DIR = os.environ.get("MUSIC_OUT", "/workspace/attachments")
BILI_COOKIES = "/tmp/bili_ck.txt"


def _ffmpeg_path():
    """找一个能用的 ffmpeg：PATH 里的，或 /root/bin，或 imageio-ffmpeg 自带的。"""
    p = shutil.which("ffmpeg")
    if p:
        return p
    for c in ("/root/bin/ffmpeg", "/usr/local/bin/ffmpeg", "/usr/bin/ffmpeg"):
        if os.path.isfile(c) and os.access(c, os.X_OK):
            return c
    try:
        import imageio_ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return None


def _fetch(url, timeout=30):
    """用 Python 直接取网页，同时保存 B 站首页 Cookie。不依赖沙箱里的 curl。"""
    jar = http.cookiejar.MozillaCookieJar(BILI_COOKIES)
    try:
        jar.load(ignore_discard=True, ignore_expires=True)
    except Exception:
        pass
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    request = urllib.request.Request(
        url,
        headers={"User-Agent": UA, "Referer": "https://www.bilibili.com/"},
    )
    try:
        with opener.open(request, timeout=timeout) as response:
            body = response.read()
        jar.save(ignore_discard=True, ignore_expires=True)
        return body
    except urllib.error.URLError as error:
        raise RuntimeError(f"B站请求失败：{error.reason}")


def bili_search(keyword, limit=8):
    """调 B 站搜索接口，返回候选视频列表。

    先访问首页拿 buvid 等 cookie：直连搜索接口会被 412/风控页拦。
    """
    _fetch("https://www.bilibili.com/", timeout=25)
    q = urllib.parse.quote(keyword)
    url = ("https://api.bilibili.com/x/web-interface/search/type"
           f"?search_type=video&keyword={q}&page=1")
    raw = _fetch(url, timeout=30).decode("utf-8", "replace").strip()
    if not raw or raw.lstrip().startswith("<"):
        raise RuntimeError("B站返回了风控页面")
    data = json.loads(raw)
    if data.get("code") != 0:
        raise RuntimeError(f"B站接口错误 {data.get('code')} {data.get('message')}")

    out = []
    for v in (data.get("data") or {}).get("result") or []:
        if len(out) >= limit:
            break
        title = re.sub(r"<[^>]+>", "", v.get("title") or "")
        title = (title.replace("&amp;", "&").replace("&quot;", '"')
                  .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">"))
        out.append({
            "bvid": v.get("bvid"),
            "aid": v.get("aid"),
            "title": title,
            "duration": v.get("duration"),
            "play": v.get("play"),
            "author": v.get("author"),
        })
    return out


def run(cmd, timeout=420, env=None):
    p = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout,
                       env=env)
    return p.returncode, (p.stdout or "") + (p.stderr or "")


def _ytdlp_env():
    """把 ffmpeg 所在目录塞进 PATH，yt-dlp 转码才找得到它。"""
    env = dict(os.environ)
    ff = _ffmpeg_path()
    if ff:
        d = os.path.dirname(ff)
        env["PATH"] = d + os.pathsep + env.get("PATH", "")
    else:
        raise RuntimeError("找不到 ffmpeg，见 SKILL.md 的依赖安装步骤")
    return env


def probe(bvid, page=1):
    """先探一下标题和时长，顺便确认链接有效。"""
    url = f"https://www.bilibili.com/video/{bvid}?p={page}"
    rc, out = run([sys.executable, "-m", "yt_dlp", "--no-warnings",
                   "--skip-download", "--print", "%(title)s\t%(duration)s",
                   url], timeout=120, env=_ytdlp_env())
    if rc != 0:
        return None, out.strip().splitlines()[-1] if out.strip() else "unknown"
    line = [x for x in out.strip().splitlines() if "\t" in x]
    if not line:
        return None, out.strip()[:200]
    title, dur = line[-1].rsplit("\t", 1)
    return {"title": title, "duration": dur}, None


def download(bvid, page=1, name=None, quality="3"):
    """下最佳音轨并转 mp3，返回 (路径, 标题, 时长秒, 错误)。"""
    os.makedirs(OUT_DIR, exist_ok=True)
    info, err = probe(bvid, page)
    if info is None:
        return None, None, None, err

    stem = name or re.sub(r"[^\w\u4e00-\u9fff-]+", "_", info["title"])[:40] or bvid
    stem = stem.strip("_") or bvid
    target = os.path.join(OUT_DIR, f"{stem}.mp3")
    # 清掉旧文件，否则 yt-dlp 会直接跳过下载
    for ext in ("mp3", "m4a", "webm", "opus"):
        p = os.path.join(OUT_DIR, f"{stem}.{ext}")
        if os.path.exists(p):
            os.remove(p)

    url = f"https://www.bilibili.com/video/{bvid}?p={page}"
    rc, out = run([sys.executable, "-m", "yt_dlp", "--no-warnings",
                   "-f", "bestaudio", "-x", "--audio-format", "mp3",
                   "--audio-quality", quality,
                   "-o", os.path.join(OUT_DIR, f"{stem}.%(ext)s"), url],
                  env=_ytdlp_env())
    if rc != 0 or not os.path.exists(target):
        tail = "\n".join(out.strip().splitlines()[-4:])
        return None, info["title"], None, tail

    try:
        dur = float(info["duration"])
    except (TypeError, ValueError):
        dur = None
    return target, info["title"], dur, None


def stop_all(sessions=("music", "bgma", "music1", "t1")):
    done = []
    for s in sessions:
        try:
            rc, _ = run(["android-player", "stop", s], timeout=30)
        except FileNotFoundError:
            break
        if rc == 0:
            done.append(s)
    try:
        rc, out = run(["android-player", "list"], timeout=30)
    except FileNotFoundError:
        return done, ""
    return done, out.strip()


def fmt_dur(d):
    """接受秒数或 "M:SS" / "H:MM:SS" 字符串。"""
    if d is None or d == "":
        return "?"
    if isinstance(d, str) and ":" in d:
        return d
    try:
        d = int(float(d))
    except (TypeError, ValueError):
        return str(d)
    if d >= 3600:
        return f"{d // 3600}:{d % 3600 // 60:02d}:{d % 60:02d}"
    return f"{d // 60}:{d % 60:02d}"


def main():
    ap = argparse.ArgumentParser(description="B站音乐搜索与下载")
    sub = ap.add_subparsers(dest="cmd", required=True)

    s = sub.add_parser("search", help="搜索歌曲")
    s.add_argument("keyword")
    s.add_argument("--limit", type=int, default=8)

    g = sub.add_parser("get", help="下载并转 mp3")
    g.add_argument("bvid")
    g.add_argument("--p", type=int, default=1, help="分P序号，默认 1")
    g.add_argument("--name", help="输出文件名（不含扩展名）")
    g.add_argument("--quality", default="3", help="mp3 质量 0(最好)-9")

    sub.add_parser("stop", help="停掉所有播放会话")
    sub.add_parser("list", help="列出当前音频会话")

    a = ap.parse_args()

    if a.cmd == "search":
        try:
            rows = bili_search(a.keyword, a.limit)
        except Exception as e:
            print(f"搜索失败: {e}")
            return 1
        if not rows:
            print("没有找到结果。")
            return 0
        print(f"「{a.keyword}」的候选（共 {len(rows)} 条）：")
        for i, r in enumerate(rows, 1):
            print(f"{i}. {r['bvid']}  {fmt_dur(r['duration'])}  "
                  f"播放{r['play']}  {r['author']}  {r['title'][:50]}")
        return 0

    if a.cmd == "get":
        path, title, dur, err = download(a.bvid, a.p, a.name, a.quality)
        if path is None:
            print(f"下载失败: {err}")
            return 1
        size = os.path.getsize(path) / 1048576
        name = os.path.basename(path)
        print(f"标题: {title}")
        print(f"时长: {fmt_dur(dur)}   大小: {size:.1f} MB")
        print(f"路径: {path}")
        print(f"已写入工作区: /workspace/attachments/{name}")
        print(f"![{title}](minis://attachments/{name})")
        return 0

    if a.cmd == "stop":
        done, state = stop_all()
        print(f"已停止会话: {', '.join(done) if done else '（无）'}")
        print(state)
        return 0

    if a.cmd == "list":
        rc, out = run(["android-player", "list"], timeout=30)
        print(out.strip())
        return 0


if __name__ == "__main__":
    sys.exit(main())
