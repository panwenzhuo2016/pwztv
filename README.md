# 影視

### Windows 一键打包

需要 JDK 17 或更新版本、Python 3.10、Android SDK Platform 36.1 和 Build-Tools 35.0.0。电脑上的 Python 用于执行打包脚本，与 APK 是否携带 Python 运行时无关。通过 `ANDROID_HOME` 环境变量或 `local.properties` 中的 `sdk.dir` 指定 SDK；也支持项目根目录的 `.android-sdk`。首次构建需联网下载 Gradle 和依赖，启用 Python 片源支持时另需下载 Python 包。

无人值守可追加 `--no-pause`，查看帮助可追加 `--help`；构建 Debug 包可追加 `--debug`，输出到 `Release/debug`。

双击 `build_unified.bat` 可构建手机、电视共用的 ARM 32/64 位安装包。应用默认自动识别界面，也可在设置的「界面模式」中手动选择；切换后应用会重新打开。统一包在 64 位进程中无法加载仅提供 32 位版本的 MITV/P2P/P3P 原生库。

界面资源仅打包英文与中文（含简体、繁体），片源和国际频道保留。Release 开启代码和资源裁剪，并在签名前额外压缩 `assets/libmitv.so`，重新进行 16KB 原生库对齐并核对内容，其他原生库保留原压缩方式。Debug 使用 Gradle 的 `assemble…Debug` 自动签名流程，验签后原样复制 APK，不额外压缩或重新签名，默认不启用代码和资源裁剪，安装包通常更大。

默认 APK **不携带 Python 运行时**，保留当前全部片源配置和 Java、JavaScript、直接采集接口及直播能力。现有随包配置没有直接声明 Python 片源；远程 Java 插件核心受保护，移除 Python 后仍需抽样验证插件播放。以后需要 Python 脚本源，可在对应 BAT 后追加 `--with-python`，例如 `build_unified.bat --with-python`。直接使用 Gradle 时对应 `-PwithPython=true`，默认值为 `false`。完整版本仅在首次使用 Python 源时启动运行时。默认版本遇到 Python 源会提示当前版本不支持该类型片源，其他来源继续正常加载。脚本在签名前检查 APK 内容，防止 Python 组件遗漏或误带入默认包；两种构建使用相同输出文件名，后一次成功构建会覆盖同架构旧包。

Release 和 Debug 的 APK 名称相同，但输出目录和缓存独立。统一入口构建 Release 包并输出到根目录 `Release`：

| 打包入口 | 安装包 | 设备 |
| --- | --- | --- |
| `build_unified.bat` | `pantv_日期时间.apk` | ARM 32/64 位安卓手机、平板、电视、盒子、投影 |

极米需支持安装第三方安卓应用；iPhone、iPad 不支持这些 APK。

Release 复用 `.signing` 中的固定密钥，首次运行时创建；请备份整个目录，避免后续更新时变更签名。Debug 不使用 `.signing`，由 Gradle 使用当前构建环境的调试密钥；默认位置通常是用户目录下的 `.android/debug.keystore`，缺失时自动创建。恢复 Debug 构建方式不代表恢复原证书；旧包如果在其他电脑或 GitHub 上构建，仍需当时的调试密钥才能保证签名一致。Release 和 Debug 的签名通常不同，不能直接互相覆盖安装，需先核对证书。

构建失败会返回非零退出码；输出目录中可能保留上次成功的产物，以本次终端的 `SUCCESS` 和列出的文件为准。统一入口仅更新统一安装包，其他已有安装包保留。

### 来源聚合与自动换源

默认直播入口聚合国内、国际清单，同台节目合并备用线路，保留每条线路的请求头。国内按央视、卫视、地方和港澳台分组，国际按新闻、影视、体育、纪录及其他分类，频道名保留地区区别。排除 RTP 组播和明显内网地址，IPv6 来源作为后备；播放能力仍取决于设备网络和来源限制。

内置来源目录位于 `app/src/main/assets/sources.json`，随包快照位于 `sources/`。直播共有 8 份订阅，来源包括 [iptv-org](https://github.com/iptv-org/iptv)、[Free-TV](https://github.com/Free-TV/IPTV)、[Guovin](https://github.com/Guovin/iptv-api)、[fanmingming](https://github.com/fanmingming/live)、[APTV](https://github.com/Kimentanm/aptv)、[YueChan](https://github.com/YueChan/Live) 和 [suxuang](https://github.com/suxuang/myIPTV)。缺少频道地区 ID 时，按原清单明确标注的港台、地方、国际分组归类；可靠地区 ID 优先。支持镜像的 7 个目录配置了 jsDelivr 后备地址，主地址不可用时依次尝试，下载仍执行大小、超时和格式校验。

点播保留 [qist](https://github.com/qist/tvbox) 原有站点，随包配置按站点编号去重共 121 个，其中 40 个为直接采集接口，均参与原有点播和搜索流程。直接接口包含虎牙、大众，以及量子、非凡、魔都、最大、金鹰、360、U酷、1080资源库、红牛、速播等备用入口。候选参考 [vodtv/api](https://github.com/vodtv/api)、[hafrey1/LunaTV-config](https://github.com/hafrey1/LunaTV-config)、[heardic/shipinyuan](https://github.com/heardic/shipinyuan) 等公开配置，经搜索正反例、详情及媒体分片抽样筛选；排除仅 HTTP/HTTPS 不同或重复指向同一接口的地址。同片库备用域名可能共用媒体服务器，不能视为互相独立的片源。公开清单不等于全部节目可播，也不代表已收齐全网来源。

默认每 6 小时在加载时安排后台更新；下载超时、返回网页或格式错误均保留最后有效缓存，首次使用内置快照。更新不打断正在播放的节目，重新打开或刷新直播清单后使用新缓存。策略可在 `sources.json` 调整：单次下载最多 8MB、失败冷却 5 分钟、同台最多 24 条线路、每轮点播最多 20 个候选。

系统标记为低内存设备，或应用内存额度不超过 128MB 时，搜索最多同时执行 4 路，其余来源排队执行；其他设备保持 20 路。低内存设备的 Glide 图片缓存上限为应用内存额度的 1/16（最多 8MiB），位图复用池上限为 1/32（最多 4MiB），字节数组池上限为 1/64（最多 1MiB），均取与 Glide 默认预算的较小值。内存额度缺失但系统标记低内存时按 64MB 估算。这项适配保留所有片源、解码能力和播放缓冲设置；完整搜索可能更慢，图片可能更频繁重新解码或加载。主要降低并发和缓存开销，不代表 APK 明显变小，实际内存收益需设备实测。

手机和平板搜索结果页显示仍在搜索的来源数量；所有任务结束或取消后隐藏。来源分数随安装包提供，设备不再自动检测或按使用记录实时计算。搜索、展示和自动选源优先使用高分来源，未评分排在最后；用户手动选择的来源仍会保留。

点播实测首页和搜索，以首页影片名称作为搜索样本；首页无影片时尝试通用关键词。搜索匹配记 80 分，不支持搜索根据首页有无影片记 60 或 20 分，搜索无结果记 40 或 0 分，结果不匹配记 25 分，失败或超时记 0 分。直播逐个检测订阅并抽样两条线路，读取媒体数据，按可验证线路的比例评分；不能识别的媒体不当成播放成功。固定分数取两轮实测分数的平均值，未完成或不支持检测的来源保持未评分。

两轮无法访问且首页复核仍失败的内置直连源、两轮无法访问的内置直播订阅默认停用，订阅更新后仍保持停用；搜索异常但首页情况不明的插件源，以及仅因抽样线路失败的直播订阅继续保留。新导入或配置变化的来源没有对应实测记录时显示“--”，仍可手动使用。点播检测不验证所有影片播放，直播只抽样线路，结果受测试时的网络影响，不代表其他设备上的实时可用性。

首页和已加载片单按来源及配置分别缓存，重新进入或换回来源时优先显示缓存，同时在后台刷新；无网络时保留已有内容。首页数据缓存最多 48 MiB、500 个条目，图片使用 Glide 的磁盘缓存并低优先级预取已加载影片封面；系统清理缓存、来源或图片地址变化后可能需要重新下载。

播放中出现卡顿或缓冲时保持当前来源，不因卡顿自动换源。开启应用的自动换源后，直播失败会有限尝试同台其他线路，全部失败时停止。点播依次尝试解析、播放线路、其他站点；跨站校验片名和已知年份，寻找同一集并保留进度。用户关闭自动换源或关闭某站换源时尊重设置。

手机和电视的直播控制栏均可点击线路名称，打开同频道来源列表并直接选择。遇到能播但内容不符的线路，可点击“内容不符，跳过”，应用会记住该地址并尝试下一条；重启、换台和自动换线都会避开已标记地址。在列表中点选“已跳过”线路即可恢复。单线路频道也保留此入口，全部被标记时停止播放并提示恢复；内容是否正确由用户判断。

通过现有配置导入功能，也可添加自定义直播聚合订阅，无需部署服务器：

```json
{
  "lives": [{
    "name": "我的聚合直播",
    "url": "builtin://aggregate",
    "sources": [
      {"name": "来源一", "url": "https://example.com/live.m3u"},
      {"name": "来源二", "url": "https://example.org/live.txt", "header": {"User-Agent": "MyPlayer"}}
    ]
  }]
}
```

自定义清单支持现有 M3U/TXT 格式，最多 20 份订阅；没有快照时并行下载，首次等待总计最多 12 秒。只合并有可靠频道标识的同台节目；国际无标识的同名频道保守保留，避免混合不同国家节目。

运行 `py -3.10 scripts/probe_sources.py --samples-per-source 3` 可抽样检查直播清单引用、点播列表与详情以及 HLS 媒体分片，结果保存到 `build/source-research/media-probe.json`。这项检查不等于全量播放验证，也不覆盖地域限制或后续失效。

验证新增点播候选可运行 `py -3.10 scripts/probe_sources.py --candidates candidates.json --samples-per-source 3 --output build/source-research/candidates-report.json`。候选文件是包含 `name`、`api` 的 JSON 数组，可选 `key`、`from`；最多 200 条、并发 6 路，仅探测，不改应用配置。检查搜索确实匹配关键词、无结果关键词返回空列表，再抽样多个影片详情和实际媒体数据。直播探测保留每条线路的请求头、剥离展示标签。AES-128 分片会获取密钥并解密校验，需要 Python 环境安装 `pycryptodome`；不会关闭 TLS 证书验证。离线回归可运行 `py -3.10 -m unittest discover -s scripts -p test_probe_sources.py`。

### 基於 CatVod 項目

https://github.com/CatVodTVOfficial/CatVodTVJarLoader

### 點播欄位

| 欄位名稱       | 預設值  | 說明   | 其他         |
|------------|------|------|------------|
| searchable | 1    | 是否搜索 | 0：關閉；1：啟用  |
| changeable | 1    | 是否換源 | 0：關閉；1：啟用  |
| quickserch | 1    | 是否快搜 | 0：關閉；1：啟用  |
| indexs     | 0    | 是否聚搜 | 0：關閉；1：啟用  |
| hide       | 0    | 是否隱藏 | 0：顯示；1：隱藏  |
| timeout    | 15   | 播放超時 | 單位：秒       |
| header     | none | 請求標頭 | 格式：json    |
| click      | none | 點擊js | javascript |

### 直播欄位

| 欄位名稱     | 預設值   | 說明    | 其他         |
|----------|-------|-------|------------|
| ua       | none  | 用戶代理  |            |
| origin   | none  | 來源    |            |
| referer  | none  | 參照地址  |            |
| epg      | none  | 節目地址  |            |
| logo     | none  | 台標地址  |            |
| pass     | false | 是否免密碼 |            |
| boot     | false | 是否自啟動 |            |
| timeout  | 15    | 播放超時  | 單位：秒       |
| header   | none  | 請求標頭  | 格式：json    |
| click    | none  | 點擊js  | javascript |
| catchup  | none  | 回看參數  |            |
| timeZone | none  | 時區    |            |

### 樣式

| 欄位名稱  | 值    | 說明  |
|-------|------|-----|
| type  | rect | 矩形  |
|       | oval | 橢圓  |
|       | list | 列表  |
| ratio | 0.75 | 3：4 |
|       | 1.33 | 4：3 |

直式

```json
{
  "style": {
    "type": "rect"
  }
}
```

橫式

```json
{
  "style": {
    "type": "rect",
    "ratio": 1.33
  }
}
```

正方

```json
{
  "style": {
    "type": "rect",
    "ratio": 1
  }
}
```

正圓

```json
{
  "style": {
    "type": "oval"
  }
}
```

橢圓

```json
{
  "style": {
    "type": "oval",
    "ratio": 1.1
  }
}
```

### API

播放控制

type 包含 stop、prev、next、loop、play、pause、replay
```
http://127.0.0.1:9978/action?do=control&type=next
```

刷新詳情

```
http://127.0.0.1:9978/action?do=refresh&type=detail
```

刷新播放

```
http://127.0.0.1:9978/action?do=refresh&type=player
```

刷新直播

```
http://127.0.0.1:9978/action?do=refresh&type=live
```

推送字幕

```
http://127.0.0.1:9978/action?do=refresh&type=subtitle&path=http://xxx
```

推送彈幕

```
http://127.0.0.1:9978/action?do=refresh&type=danmaku&path=http://xxx
```

新增緩存字串

```
http://127.0.0.1:9978/cache?do=set&key=xxx&value=xxx
```

取得緩存字串

```
http://127.0.0.1:9978/cache?do=get&key=xxx
```

刪除緩存字串

```
http://127.0.0.1:9978/cache?do=del&key=xxx
```

### Proxy

支持 http, https, socks4, socks5

```
scheme://username:password@host:port
```

配置新增 proxy 可指定代理
靠前的 host 匹配到則使用該代理

```json
{
  "spider": "",
  "proxy": [
    {
      "name": "自訂",
      "hosts": [
        "googlevideo.com",
        "raw.githubusercontent.com"
      ],
      "urls": [
        "http://127.0.0.1:7890"
      ]
    },
    {
      "name": "全局",
      "hosts": [
        ".*."
      ],
      "urls": [
        "socks5://127.0.0.1:7891"
      ]
    }
  ]
}
```

### Hosts

```json
{
  "spider": "",
  "hosts": [
    "cache.ott.*.itv.cmvideo.cn=base-v4-free-mghy.e.cdn.chinamobile.com"
  ]
}
```

### Headers

```json
{
  "spider": "",
  "headers": [
    {
      "host": "gslbserv.itv.cmvideo.cn",
      "header": {
        "User-Agent": "okhttp/3.12.13",
        "Referer": "test"
      }
    }
  ]
}
```

### 爬蟲本地代理

Java

```
proxy://
```

```
Proxy.getUrl(boolean local)
```

Python

```
proxy://do=py
```

```
getProxyUrl(boolean local)
```

JS

```
proxy://do=js
```

```
getProxy(boolean local)
```

### 配置範例

[本地/線上](other/sample/config.json)

### 飛機群

[討論群組](https://t.me/fongmi_official)  
[發布頻道](https://t.me/fongmi_release)

### 贊助

![photo_2024-01-10_11-39-12](https://github.com/FongMi/TV/assets/3471963/fdc12771-386c-4d5d-9a4d-d0bec0276fa7)

### Star

[![Star History Chart](https://api.star-history.com/svg?repos=FongMi/TV&type=Date)](https://www.star-history.com/#FongMi/TV&Date)
