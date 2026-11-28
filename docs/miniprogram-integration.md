# 小程序联调

## 启动

需要 Java 21+ 与 Maven。项目未内置模拟登录或固定 token；测试中 mock 微信不影响运行时。

```sh
export WECHAT_APP_ID=wxfeff36cda3b04ade
# 在本机私密环境中设置 WECHAT_APP_SECRET，不写入源码。
export CATALOG_FILE="$PWD/data/catalog.local.json"
export TERMS_URL='https://你的域名/terms'
export PRIVACY_URL='https://你的域名/privacy'
mvn spring-boot:run
```

默认端口 8080，默认数据库 `data/learning.mv.db`，重启保留数据。可用 `DB_URL`、`DB_USER`、`DB_PASSWORD` 切换 MySQL。`schema.sql` 仅创建本应用表，不改动现有 highso 表。首次启动自动执行幂等建表；后续结构修改应新增版本迁移，不能直接覆盖已有生产结构。不要同时启动两个进程访问同一个 H2 文件。

`.env.example` 是配置清单，不会自动加载。真实小程序需 HTTPS 域名并在微信后台配置 request 合法域名；开发工具可使用本机地址，真机不能用电脑的 localhost。

## 题库

```sh
tools/data-explorer/.venv/bin/python scripts/export_learning_catalog.py --output data/catalog.local.json
```

使用已有 explorer 的本地数据库配置或 DB_* 环境变量，只读源数据库。也可以 `--snapshot path.json` 转换已有快照。启动设置 CATALOG_FILE 后按 ID 导入，未出现在新目录中的旧记录标为准备中，已答题快照保留。

格式包含 category、subject、chapter、question、paper 五个数组。科目内部 id 为 categoryId:subjectId，接口 subjects 返回原 subjectId。题目标识 practice:ID / paper:ID。无法确定选项/答案映射的题不可发布；应核验来源格式后扩展转换器，不能猜答案。

试卷默认 PREPARING：核验后在目录中设置 `durationSeconds`、每题 `questionScores`、`kind=PAST_PAPER/MOCK` 及 `availability=AVAILABLE`。来源 OTHER 不能直接视为模拟卷。知识正文未导入时显示准备中，但同章节已导入的题可以练习。目录包含答案，必须留在服务端，不能作为静态资源托管。

## 登录和请求

1. GET `/api/v1/agreements/current`，展示链接并取得版本。
2. 用户同意后调用 wx.login，将 code 和 consent 提交 `/api/v1/auth/wechat/login`。
3. 保存返回的 accessToken、refreshToken；业务请求附带 Bearer token。
4. 401 TOKEN_EXPIRED 时串行调用 `/auth/refresh` 并替换两个 token。禁止并发重复刷新；其他 401 重新登录。
5. POST `/auth/logout` 撤销当前会话。

```js
const baseUrl = 'https://你的域名/api/v1'
function request(path, method = 'GET', data, extraHeaders = {}) {
  const token = wx.getStorageSync('accessToken')
  return new Promise((resolve, reject) => wx.request({
    url: baseUrl + path, method, data,
    header: { 'content-type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}), ...extraHeaders },
    success: r => r.statusCode < 300 && r.data.success ? resolve(r.data.data) : reject(r.data),
    fail: reject
  }))
}
// consent 中版本来自 agreements/current，accepted 来自用户真实勾选。
function login(consent) {
  return new Promise((resolve, reject) => wx.login({
    success: async ({code}) => {
      try {
        const result = await request('/auth/wechat/login', 'POST', {code, consent})
        wx.setStorageSync('accessToken', result.accessToken)
        wx.setStorageSync('refreshToken', result.refreshToken)
        resolve(result.user)
      } catch (e) { reject(e) }
    }, fail: reject
  }))
}
```

## 章节练习顺序

- GET `/study/categories` → `/study/categories/{id}/subjects`。
- GET `/study/home?categoryId=...&subjectId=...`。
- GET `/study/chapters?categoryId=...&subjectId=...`，展开时加 parentId。
- POST `/study/practice-sessions`，body `{categoryId,subjectId,mode:"CHAPTER",chapterId}`，header `Idempotency-Key` 为客户端生成 UUID。同一次提交重试复用 key，新练习使用新 key。
- GET `/study/practice-sessions/{id}/questions`。
- PUT `/study/practice-sessions/{id}/answers/{questionId}`，body `{selectedOptions:["C"],elapsedSeconds:32,revision:0}`。
- 练习立即返回解析；考试仅保存草稿，返回新 revision，下次修改传入新 revision。
- POST `/study/practice-sessions/{id}/finish`，同样携带 Idempotency-Key。
- GET `/study/practice-sessions/{id}/results/{questionId}` 获取结果。

全部路径、请求字段见 learning-api-design.md。列表分页 page/pageSize；ID 始终按字符串传输。正确率 0～1，无已判题时为 null。statistics 顶层为累计统计，daily 为所选日期范围；每日连续天数按上海日期。

## 当前实现与设计的存储差异

联调版使用 JDBC 的 app_document 表按 namespace/doc_id 持久化各业务实体，数据库锁保证并发刷新、答题和收藏幂等；不是内存 Mock。为了快速兼容 H2/MySQL，尚未拆成设计中的多张规范化表，所有学习请求串行持有数据库锁，统计扫描记录。这适合初期联调，不适合大规模生产流量；生产扩容前应拆表、索引和细化锁粒度。现有 highso 数据通过显式导出导入同步，不实时反映源库变更。

头像目前仅系统头像，上传后才能开放自定义 URL。协议正文需部署方提供。微信联调需要真实 wx.login code；本仓库测试不替代微信真机联调。未导入的内容返回空列表或 PREPARING，不填充预览里的示例题量。

## 验证

`mvn test` 使用隔离的内存数据库；`mvn package` 生成可执行 jar。健康检查 GET `/api/v1/health`。错误包含 code/traceId；请反馈路径、HTTP 状态和 traceId，勿提供 token、secret 或完整微信请求 URL。
