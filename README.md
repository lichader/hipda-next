# HiPDA Next

**HiPDA 论坛的非官方 Android 客户端**

HiPDA Next 是 [HiPDA 论坛](https://www.4d4y.com/forum/)的非官方 Android 客户端，从 HiPDA·NG 分叉而来，继续维护。界面用 Jetpack Compose 和 Material 3 Expressive 重新做过，以帖子内容为主，打开快、滑动顺；同时尽量少给论坛服务器添负担：不批量预读，加载失败也不在后台反复重试。

<table>
  <tr>
    <td><img src="docs/images/readme/01-thread-list.png" width="200" alt="帖子列表"></td>
    <td><img src="docs/images/readme/02-thread.png" width="200" alt="看帖：图片、头像和“以下未读”"></td>
    <td><img src="docs/images/readme/03-quick-reply.png" width="200" alt="在键盘上方快速回复某一楼"></td>
    <td><img src="docs/images/readme/06-dark-long-picture.png" width="200" alt="深色主题和长图"></td>
  </tr>
  <tr>
    <td align="center">帖子列表</td>
    <td align="center">看帖</td>
    <td align="center">快速回复</td>
    <td align="center">深色主题和长图</td>
  </tr>
  <tr>
    <td><img src="docs/images/readme/04-new-thread-poll.png" width="200" alt="发新帖并发起投票"></td>
    <td><img src="docs/images/readme/05-messages.png" width="200" alt="短消息"></td>
    <td><img src="docs/images/readme/07-appearance.png" width="200" alt="外观与字号"></td>
    <td></td>
  </tr>
  <tr>
    <td align="center">发帖和投票</td>
    <td align="center">短消息</td>
    <td align="center">外观与字号</td>
    <td></td>
  </tr>
</table>

截图中的用户、帖子和图片都是虚构的。

## 下载

- **正式版**：在 [GitHub Releases](https://github.com/lichader/hipda-next/releases/latest) 下载最新的 `hipda-next-N.apk`。版本号是整数，每次发布加 1。
- **测试版**：每次代码合并后自动构建，在 [alpha 预发布](https://github.com/lichader/hipda-next/releases/tag/alpha)下载 `hipda-next-alpha.apk`，比正式版新，也可能不太稳定。
- 装好以后可以在设置里检查更新、选择正式版或测试版，并每天自动检查；有新版本时在应用内下载并安装。

支持 Android 7.0 及以上。HiPDA Next 是一个新的应用，可以和旧版 HiPDA 同时安装，需要重新登录。更新托管在 GitHub 上，在部分网络下可能较慢。

## 功能

### 逛论坛

- 版块在侧边栏里切换，记住上次看的版块，每个版块也记住上次选的分类。
- 帖子列表可以按回复时间或发表时间排序，可以显示或隐藏置顶帖，按主题分类筛选。
- 回复数旁边显示新回复数；看过的帖子颜色变浅，有新回复时重新出现小圆点。
- 打开列表时先显示上次的内容，同时在后台刷新；点底部导航栏回到顶部。
- “新帖”页看最近一天的新帖。
- 搜索标题或全文，可以只搜当前版块。
- 帖子里的站内链接在应用内打开，网页链接用应用内浏览器打开；也可以直接输入站内地址打开。

### 看帖

- 连续滚动，读到页尾前自动加载下一页。
- 记住读到哪一楼，再次打开时回到那里，并用“以下未读”标出上次之后的新回复。
- 页码胶囊显示当前页和楼层，点开可以跳到任意一页或某一楼；“最早”“最新”一键到帖子开头或最新回复。
- 只看楼主。
- 图片先显示缩略图，并提前占好位置，加载完页面不跳。
- 长图在帖子里只显示开头一截，标着“长图 · 点击查看全图”，点开看全图。
- 看大图：可以缩放、左右切换，可以保存和分享。
- 论坛表情原样显示；很长的引用折叠成三行，点开看全文。
- 可以选择和复制帖子文字、分享帖子、复制帖子地址。
- 投票帖可以查看结果并投票。
- 黑名单用户的帖子自动隐藏。
- 收藏、关注帖子，举报帖子。
- 快速回复：在键盘上方直接回复楼主或某一楼，可以加表情和图片，写长了一键转到完整编辑器。

### 发帖和回复

- 发新帖、回复、引用、编辑和删除自己的帖子。
- 上传图片：大小合适的图片（包括 GIF）直接上传原图，太大的自动压缩，照片方向保持正确。
- 表情面板，记住最近用过的表情。
- 发新帖时可以发起投票：单选或多选、限定天数、投票后才能看结果、公开投票人。
- 草稿：离开编辑器时自动保存草稿，下次打开时恢复，标题、回复对象和已上传的图片都保留；最多保留 50 条，30 天没改动的自动删除；快速回复没发出的内容也会留着。
- 草稿页：没发出去或不确定是否发出的帖子可以检查、重发或编辑；草稿列出类型、帖子、开头和修改时间，点一下回到帖子接着写，删除后可以撤销。
- 可以给帖子加小尾巴。

### 消息和个人

- 短消息：按对话查看和回复，可以搜索，也可以写新短消息。
- 信息提醒：有人回复或引用你的帖子时在这里看到。
- 新消息通知，可以设置通知声音和免打扰时段。
- 收藏与关注：可以搜索，可以一次取消多个。
- 浏览记录：看过的帖子，可以搜索。
- 我的帖子、我的回复。
- 用户信息：查看资料和他的帖子，发短消息，加入或移出黑名单。
- 黑名单与论坛同步，在侧边栏打开管理。

### 账号

- 登录在底部面板中完成，支持安全提问。
- 保存多个账号，在头像菜单里切换。
- 不在设备上保存密码；登录过期后重新登录即可。

### 外观

- 浅色、深色或跟随系统；深色主题可以选深色或纯黑。
- Android 12 及以上可以使用壁纸颜色（Material You），默认是 HiPDA 蓝。
- 字体大小可以跟随系统，也可以单独设置，调整时有帖子预览。
- 自定义字体：导入手机里的字体（TTF、OTF），或在字体库中一键下载开源中文字体：霞鹜文楷 轻便版、思源宋体、朱雀仿宋。

### 折叠屏和平板

- 展开的折叠屏和平板上，帖子列表和帖子并排显示；列表宽度可以拖动调整，也可以收起。
- 回复时编辑器在帖子旁边打开。
- 半折叠（桌面模式）时，帖子在上半屏，阅读控制和编辑器在下半屏。

<img src="docs/images/readme/08-tablet-two-panes.png" width="720" alt="平板上帖子列表和帖子并排">

### 对论坛服务器友好

- 只在需要时加载：帖子最多提前加载下一页，不批量预读帖子或图片。
- 帖子图片先加载缩略图，点开才加载原图。
- 页面加载失败时显示“重试”，由你决定是否再试，不会在后台一直重试。
- 开启通知时每 15 分钟检查一次新消息，自动检查更新每天一次，都只在联网时进行。

### 其它

- 崩溃后可以在应用内报告问题，设置中也有意见反馈入口；报告在 GitHub 上提交，不经你确认不会发送任何内容。
- 系统备份不包含 Cookie 和上传用的临时文件。

# 权限说明

- android.permission.INTERNET 必需，用于访问 HiPDA 论坛服务器及图片、更新服务器等。
- android.permission.ACCESS_NETWORK_STATE 必需，用于判断是否联网：断网时给出提示，消息检查和更新检查只在联网时进行。
- android.permission.POST_NOTIFICATIONS 可选，Android 13 及以上显示新消息通知时需要。
- android.permission.REQUEST_INSTALL_PACKAGES 可选，在应用内安装更新时需要；每次安装都由你在系统界面确认。
- android.permission.WRITE_EXTERNAL_STORAGE 可选，仅 Android 9 及以下保存下载文件和图片时需要。

# 开发者

本地开发环境的搭建见 [docs/local-development-setup.md](docs/local-development-setup.md)，项目结构、构建命令和提交约定见 [CLAUDE.md](CLAUDE.md)。README 的截图由 `scripts/readme-screenshots.sh` 生成。

# 致谢

多谢 HiPDA·NG 作者绿皮怪兽（GreenSkinMonster）及原作者 jejer 的分享。  
HiPDA·NG 发布帖 https://www.4d4y.com/forum/viewthread.php?tid=1579403  
原项目发布于 https://www.4d4y.com/forum/viewthread.php?tid=1408844

## Credits
- HiPDA简洁版 - https://bitbucket.org/jejer/hipda/
- Android Cookie Store - https://github.com/gotev/android-cookie-store
- Android Iconics - https://github.com/mikepenz/Android-Iconics
- Compressor - https://github.com/zetbaitsu/Compressor
- Emoji - https://github.com/vanniktech/Emoji
- Emoji Java - https://github.com/vdurmont/emoji-java
- Glide - https://github.com/bumptech/glide
- Jsoup - http://jsoup.org/
- OkHttp - https://github.com/square/okhttp
- Subsampling Scale Image View - https://github.com/davemorrissey/subsampling-scale-image-view
- ViewPump - https://github.com/InflationX/ViewPump
