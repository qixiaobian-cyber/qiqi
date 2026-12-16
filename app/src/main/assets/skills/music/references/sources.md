# 各音源实测结论（2026-10）

结论先行：**只有 B 站能"搜到 → 拿到音频 → 转码播放"完整走通。**

| 音源 | 搜索 | 取音频 | 说明 |
|---|---|---|---|
| **B 站** | ✅ | ✅ | 唯一通路。搜索接口需首页 cookie，否则 412 或返回风控 HTML |
| 网易云 | ❌ | ❌ | 站点本身连不上：`Connection reset by peer`（`music.163.com` / `speech` 同类 IPv6 问题） |
| QQ 音乐 | ✅ | ❌ | 搜索接口开放；`vkey` 返回 `purl` 为空（付费/需登录）；yt-dlp 报 `only available for registered users` |
| 酷我 | ❌ | ❌ | 站点 200，但 API 返回 `{"success":false,"message":"The request is illegal!"}`；yt-dlp 的 `kuwo` 提取器不认 `play_detail` URL，`kuwo:song/...` 也报 unsupported scheme |
| YouTube | ❌ | ❌ | `000`，网络不通 |

## 关于网易云的细节

yt-dlp 里确实有 `netease:song` / `netease:playlist` / `netease:album` / `netease:mv` / `netease:djradio` 五个提取器，但实际请求被 reset，无法使用。

## 关于手机端播放

- `android-player play <session> <本地路径>` **能用**，只认本地文件。
- **但会产生重复播放**：聊天里 mp3 内嵌播放条 → 用户点它有声音；`android-player` 又起一个系统会话 → 两处同时响，界面暂停停不掉。
- 因此：**平时只给文件，不起会话**。用户说"停"才执行 `music.py stop`。

## 关于登录

网易云/QQ音乐需要登录的歌曲一律不碰。不给账号、不导 cookie、不绕会员限制。
用户坚持时如实说明：这是"替用户以本人身份获取其账号数据"，不做。

## 可用替代

用户要查自己的订单/快递/账号内容时：请用户在手机上自查，或把**运单号/取件码/截图**发过来，由助手整理与查询公开信息。
