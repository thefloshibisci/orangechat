# QQ / 微信发送备用（`.zip.txt` 改后缀副本）

## 为什么 QQ 发不出去

技能 ZIP 里含有 `.py` 脚本、`.ttf` 字体、嵌套的模板/演示 ZIP 等；QQ/微信对「压缩包内含脚本/嵌套压缩包」常有安全风控，可能直接提示发送失败/风险拦截（文件本身没有坏，SHA-256 可校验）。

**最稳的办法**：用 `.zip.txt` 改后缀副本发送（本目录提供 WorkBuddy 版；通用版可按下面说明本地改名，或直接发链接）。接收方下载后把文件名末尾的 `.txt` 去掉、改回 `.zip` 即可（内容与 ZIP 逐字节相同，SHA-256 一致）。

也可以直接发 GitHub 下载链接（纯文本，QQ 不会拦）：

- 仓库 `release/` 目录：<https://github.com/yuny6617/orangechat/tree/feat/native-theme-system/release>
- 通用完整版 ZIP：<https://github.com/yuny6617/orangechat/raw/feat/native-theme-system/release/watermelonchat-theme-author-skill-1.0.0.zip>
- **WorkBuddy 版 ZIP（推荐给 WorkBuddy 用户，仅 343 KB）**：<https://github.com/yuny6617/orangechat/raw/feat/native-theme-system/release/watermelonchat-theme-author-workbuddy-1.0.0.zip>

## 本目录文件

| 文件（直接发这个） | 改回后得到 | 大小 | SHA-256（改回后 ZIP 的哈希） |
| --- | --- | ---: | --- |
| `WatermelonChat-Theme-Author-WorkBuddy-1.0.0.zip.txt` | `WatermelonChat-Theme-Author-WorkBuddy-1.0.0.zip`（WorkBuddy 版） | 351,779 B | `0dc9318ee7aa90ea374bee153351ea56d024b5ab9e220bae3967b8343a77d4d1` |

**通用完整版（`release/watermelonchat-theme-author-skill-1.0.0.zip`，9,459,645 B，SHA-256 `1d66393c2c3a920a15c501207a9da5e42b7146fe4e58dfc0a3adb57b4c1b9be2`）**：没有在仓库里重复存一份（会被计入 Git）；需要 QQ 发送时，把它复制到别处并改名成 `WatermelonChat-Theme-Author-Skill-1.0.0.zip.txt` 再发即可（本机 `D:\DSH-Work\rt\qq\` 已放了一份改好名的副本可直接发；或直接发上面的 GitHub 链接）。

## 接收方操作

1. 保存收到的 `...zip.txt`，重命名为 `...zip`（去掉 `.txt`）。
2. 用系统校验 SHA-256 是否与上表一致（PowerShell：`Get-FileHash .\xxx.zip -Algorithm SHA256`；macOS：`shasum -a 256 xxx.zip`）。
3. **WorkBuddy 用户**：用 WorkBuddy 版 ZIP —— WorkBuddy 桌面「上传技能 / 导入技能」，或解压到 `~/.workbuddy/skills/watermelonchat-theme-author/`；若上架到 WorkBuddy 开放平台，直接上传 ZIP（根层含 `SKILL.md`，≤3MB，无外链）。
4. **Claude Code / Codex / DSH 等**：用通用完整版 ZIP —— 解压到对应 skills 目录（如 `~/.claude/skills/`、`~/.agents/skills/`、`~/.dsh/skills/`）。它会得到 `watermelonchat-theme-author/` 文件夹。
5. 开始用：对 AI 说「用 watermelonchat-theme-author 帮我做一个 ×× 主题，浅色图…深色图…，作者深屿」。

## 如果 `.zip.txt` 也被拦

- 直接发上面的 GitHub 链接（QQ 能发链接），让对方用浏览器下载。
- 或把 `.zip.txt` 再改名为 `.txt`/`.zbak`（QQ 按普通文件发送），接收方改回 `.zip`。
- 或把文件上传到网盘/临时文件分享后发链接（注意不要公开个人数据；本技能包无个人数据）。
- 不要反复原样重发 `.zip`；也无需把 ZIP 拆开或伪装成图片。
