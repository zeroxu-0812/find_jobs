# 外资企业岗位投递

在现有 Boss 直聘/猎聘等国内平台之外，新增一条外资企业渠道：从公开 ATS
（Applicant Tracking System，企业用的招聘系统）Job Board API 同步岗位，
过滤出中国 / 香港 / APAC / Remote 岗位，AI 打分、生成英文 cover letter，
最后打开申请页自动预填表单、人工确认提交。

## 渠道原理

很多外资企业的招聘页托管在 Greenhouse、Lever、Ashby 这三家 ATS 上，
它们都提供**公开、无需登录**的 Job Board API：

| 平台 | 接口 | 申请页 |
|---|---|---|
| Greenhouse | `GET https://boards-api.greenhouse.io/v1/boards/{board}/jobs?content=true` | 岗位页下方表单（`#app`） |
| Lever | `GET https://api.lever.co/v0/postings/{company}?mode=json` | `{hostedUrl}/apply` |
| Ashby | `GET https://api.ashbyhq.com/posting-api/job-board/{board}?includeCompensation=true` | `{jobUrl}/application` |

本功能只读这些公开接口，**不做 LinkedIn/Indeed 等平台的登录态爬取**，
也不需要任何账号或密钥。单个渠道拉取失败（公司改名、board 下线、网络问题）
只会记录在该渠道的「上次同步错误」里，不影响其他渠道。

预置种子公司（写入前逐个实测接口能返回岗位）：

- Greenhouse：Stripe、GitLab、Cloudflare、Airbnb
- Lever：Palantir、Ro
- Ashby：OpenAI、Notion、Supabase

## 如何新增一家公司

在「外资企业岗位 → 渠道管理」里添加：选平台、填 board token 和公司名。
board token 就是招聘页 URL 里公司名那一段，例如：

- `https://boards.greenhouse.io/stripe` 或 `https://job-boards.greenhouse.io/stripe` → Greenhouse，token = `stripe`
- `https://jobs.lever.co/palantir` → Lever，token = `palantir`
- `https://jobs.ashbyhq.com/openai` → Ashby，token = `openai`

找 token 的方法：打开目标公司的官网 Careers 页，看它跳转到哪个域名；
或直接试接口：`curl https://boards-api.greenhouse.io/v1/boards/<token>/jobs`
能返回 JSON 岗位列表就对了（404 说明这家公司不在这个平台或 token 写错）。

## 全流程

1. **填档案**：「申请人档案」填姓名、邮箱、电话、LinkedIn/GitHub、
   简历文件绝对路径、个人摘要（建议英文）。只存本机 SQLite，不上传任何地方。
2. **设过滤**：「过滤与投递配置」默认地点白名单含
   China / 上海 / 北京 / 深圳 / 广州 / 杭州 / Hong Kong / Remote / APAC / Singapore；
   可加必须包含/排除的关键词（如只看 `java, backend`，排除 `intern, sales`）。
   注意 "Remote - USA" 这类只对特定国家开放的远程岗会被自动过滤，
   同时面向 APAC/Global 的远程岗会保留。
3. **同步**：点「同步全部渠道」。岗位按 `provider + external_id` 去重入库；
   不符合过滤的标为「已过滤」，符合的标为「新岗位」。
   重新同步只更新岗位内容，已收藏/已投递的状态不会被回退。
4. **AI 匹配**：岗位详情里点「AI 匹配打分」，用档案摘要对岗位描述打 0-100 分并给理由。
   需要先在「连接设置」配置好模型接口（BASE_URL/API_KEY/MODEL），没配会明确报错。
5. **Cover letter**：点「生成 Cover Letter」生成英文求职信并存库，可一键复制。
6. **投递**：点「投递（预填表单）」，会在共享浏览器里打开申请页，
   按档案预填姓名/邮箱/电话/LinkedIn/GitHub/cover letter 并上传简历，
   然后**停在提交前**。你检查一遍（验证码、签证/薪资等自定义问题需要手动完成），
   手动点提交，再回来把状态标为「已投递」。
   浏览器不可用或预填失败时岗位会标为「投递失败」并记录原因，
   仍可点「打开申请页（手动投递）」+ 复制 cover letter 手动完成。
7. **跟进**：状态流转 新岗位 → 已收藏 → 投递中 → 已投递 → 面试中/已拒绝，
   列表顶部有各状态计数，可按状态/公司/关键词筛选。

## auto_submit 为什么默认关闭

「过滤与投递配置」里有「自动提交」开关，默认关闭，强烈建议保持关闭：

- 提交一旦点下去**无法撤回**，预填错字段、传错简历都会直接送到招聘方；
- 很多 ATS 有验证码、EEO 自愿披露、签证/薪资等自定义问题，自动填无法可靠处理，
  强行提交要么失败要么填错；
- 部分公司对自动化投递有明确政策，人工确认这一步是合规和质量的双保险。

开启后点投递会直接点击提交并检测成功提示，检测不到会标为投递失败并提示
去浏览器确认，绝不会假装投递成功。

## 接口一览（/api/foreign）

- `GET/POST /boards`、`PUT/DELETE /boards/{id}`：渠道增删改、启停
- `POST /sync?boardId=`：同步全部启用渠道（或指定一家），返回新增/更新/过滤统计
- `GET /jobs?status=&company=&keyword=&page=&size=`：岗位分页列表
- `GET /jobs/stats`、`GET /jobs/{id}`、`PATCH /jobs/{id}/status`：统计、详情、状态流转
- `POST /jobs/{id}/match`：AI 匹配打分
- `POST /jobs/{id}/cover-letter`：AI 生成 cover letter
- `POST /jobs/{id}/apply`：打开申请页预填（auto_submit 开启时才提交）
- `GET/PUT /profile`、`GET/PUT /config`：申请人档案、过滤与投递配置

## 已知限制

- 只覆盖 Greenhouse/Lever/Ashby 三家 ATS；用 Workday、SmartRecruiters、
  自研招聘站的公司（如很多大厂）不在范围内，可手动添加其 ATS board（如有）。
- 预填按常见字段名/label 匹配，个别公司的自定义问题填不上，需要手动补；
  表单结构大改时预填可能失败，失败会明确报错并保留手动投递路径。
- 同步是全量拉取，岗位多的公司（如 Stripe、OpenAI 数百个岗位）一次同步可能要一两分钟。
- 岗位下线后本地记录不会自动删除，投递前请以申请页是否还能打开为准。
