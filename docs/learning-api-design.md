# 微信授权与学习模块 API 设计 v1

状态：接口已实现并通过本地集成测试；微信真实 code 联调尚未完成。JDBC 文档式持久化与原设计拆表方案的差异见 miniprogram-integration.md。依据根目录 design-preview.html 与 scripts 下现有题库 DDL。范围包含登录、个人学习偏好和全部学习入口；不包含社区动态、私信。预览未定义课程播放器和购买流程，不凭空引入付费课程。

## 1. 公共约定

- 基础路径 `/api/v1`，HTTPS、JSON、UTF-8。表内路径均省略基础路径。
- 保留现有包装 `{success,data,message}`，错误额外增加稳定 `code`、`traceId`；成功 message 为 OK。HTTP 状态不能始终返回 200。
- 所有 ID 输出字符串，避免 JavaScript 大整数精度损失。时间为 ISO 8601 UTC；每日一题、连续天数按 Asia/Shanghai 自然日。
- 分页请求 `page=1&pageSize=20`，page≥1，pageSize 1～100；响应 `{items,page,pageSize,total}`。默认按业务排序值、ID 稳定排序。
- `categoryId` 为考种、`subjectId` 为科目，必须联合校验。章节、试卷、题目必须属于同一组合。
- 登录接口之外，标记“公开”的接口允许游客；其余要求 `Authorization: Bearer <accessToken>`。用户身份只从服务端会话取，不接受请求中的 userId 作为授权依据。携带无效 token 返回 401，不降级为游客。
- 空列表正常返回；未准备内容 `availability=PREPARING`、禁止开始；不把预览示例或来源声明题量当作实际可用题量。
- 请求字段白名单；标题和笔记按纯文本处理，题库 HTML 服务端清洗脚本、事件和危险 URL。

## 2. 微信授权

按微信小程序 wx.login 登录设计（不是公众号网页 OAuth）。服务端配置 `WECHAT_APP_ID=wxfeff36cda3b04ade`、`WECHAT_APP_SECRET`；用户提供的密钥只在部署环境注入，不写入文档、源码、日志或前端。

流程：前端展示协议 → 用户勾选 → wx.login 获取 code → 提交后端 → 后端调用微信 code2Session → 按 `(appid,openid)` 唯一键创建或读取用户 → 签发本系统会话。openid、unionid、session_key 不返回前端，不能由前端传入替代微信校验。昵称、头像不由登录自动获取，单独由用户编辑。

| 方法与路径 | 权限 | 请求 | data |
|---|---|---|---|
| GET /agreements/current | 公开 | 无 | `{termsVersion,privacyVersion,termsUrl,privacyUrl}` |
| POST /auth/wechat/login | 公开 | `{code,consent:{accepted:true,termsVersion,privacyVersion}}` | `{accessToken,expiresIn:7200,refreshToken,refreshExpiresIn:2592000,isNewUser,user}` |
| POST /auth/refresh | 公开 | `{refreshToken}` | 轮换后的 token 对与有效期 |
| POST /auth/logout | 登录 | 无 | null，撤销当前会话及其刷新凭证 |
| GET /users/me | 登录 | 无 | `{id,nickname,avatarUrl,examCategoryIds,selectedCategoryId,selectedSubjectId}` |
| PATCH /users/me | 登录 | 可选 `{nickname,avatarUrl,examCategoryIds}` | 更新后的 user |
| PUT /users/me/study-preference | 登录 | `{categoryId,subjectId}` | 当前选择 |

code 必填、最大 512 字符；拒绝过期协议版本（409 AGREEMENT_UPDATED）。nickname 1～32 字符；头像仅接受本平台上传所得 HTTPS URL。头像文件上传不属于本设计，未接入时只允许系统头像。考种列表最多 10 个且均需存在。

会话采用安全随机的 256 bit 不透明 token，数据库仅存 SHA-256 摘要；access 2 小时、refresh 30 天。刷新在事务内原子消费旧凭证并轮换，检测重复刷新即撤销该会话族；客户端串行刷新。退出后旧 access 立即失效。协议同意记录版本、用户、时间；不存原始登录 code。微信请求连接超时 3 秒、总超时 5 秒；不自动重放 code。登录按 IP 与账号分层限流，默认 IP 每分钟 30 次，返回 429 和 Retry-After。微信错误、完整请求 URL、凭证不得直接输出日志。

微信 code2Session 服务端调用：`GET https://api.weixin.qq.com/sns/jscode2session`，参数 appid、secret、js_code、grant_type=authorization_code。无效/已使用 code 返回 400 WECHAT_CODE_INVALID，微信不可用返回 503 WECHAT_UNAVAILABLE，配置缺失返回 503 AUTH_NOT_CONFIGURED。unionid 可为空，不依赖它创建账号。游客无需签发假用户 token，只可浏览公开内容。

参考官方入口：https://developers.weixin.qq.com/miniprogram/dev/server/API/user-login/api_code2session.html 。本次工具无法读取官方页面正文，实施前应核对最新错误码和平台调用限制；未使用所提供密钥调用微信。

## 3. 考种、首页、知识点

| 方法与路径 | 权限 | 请求 | data |
|---|---|---|---|
| GET /study/categories | 公开 | 无 | `{items:[{id,name,availability}]}` |
| GET /study/categories/{categoryId}/subjects | 公开 | 无 | `{items:[{id,name,shortName,sortOrder,availability}]}` |
| GET /study/home | 公开 | query categoryId,subjectId | `{category,subject,knowledgeAvailable,questionCount,progress,dailyQuestion,pastPapers,mockPapers}` |
| GET /study/chapters | 公开 | query categoryId,subjectId,parentId（省略取根） | `{items:[ChapterNode]}` |
| GET /study/knowledge/nodes | 公开 | 同章节查询 | `{items:[KnowledgeNode]}` |
| GET /study/knowledge/nodes/{nodeId} | 公开 | 无 | `{id,parentId,title,nodeType,contentHtml,availability,childrenComplete}` |
| PUT /study/knowledge/nodes/{nodeId}/progress | 登录 | `{completed:true}` | `{nodeId,completed,completedAt}` |
| GET /study/statistics | 登录 | query categoryId,subjectId,from,to | `{attemptCount,correctCount,accuracy,uniqueAnsweredCount,questionCount,wrongCount,favoriteCount,studySeconds,daily:[{date,attemptCount,correctCount,studySeconds}]}` |

ChapterNode：`{id,parentId,name,nodeType,hasChildren,childrenComplete,questionCount,availability,progress}`。nodeType=PART/CHAPTER/SECTION/KNOWLEDGE_POINT/UNKNOWN，不猜测未确认的层级。progress 为 `{uniqueAnsweredCount,attemptCount,correctCount,accuracy}`；游客返回 null。KnowledgeNode 为同一目录结构加 `hasContent`，空知识正文显示准备中。

首页 pastPapers/mockPapers 各返回 `{completedCount,totalCount}`；dailyQuestion 返回 `{date,available,answered,streakDays}`，游客 answered/streakDays 为 null。章节 questionCount 为当前节点及后代的可用题去重数；导入节点不完整时 childrenComplete=false。统计日期区间默认最近 30 天、最多 366 天；from/to 按上海日期且 from≤to。

## 4. 练习、答题与解析

统一 questionId 使用 `practice:<source_question_id>` 与 `paper:<source_question_id>`，防止现有两张题目表 ID 冲突；接口内部必须验证来源枚举和数值格式，不拼接 SQL 表名。

| 方法与路径 | 权限 | 请求 | data |
|---|---|---|---|
| POST /study/practice-sessions | 登录 | `{categoryId,subjectId,mode,chapterId?,paperId?,limit?}` | `{id,status,mode,total,currentIndex,startedAt,expiresAt}` |
| GET /study/practice-sessions/{sessionId} | 登录 | 无 | 会话摘要及 `{items:[{questionId,index,answered,marked}],remainingSeconds}` 答题卡 |
| GET /study/practice-sessions/{sessionId}/questions | 登录 | query page,pageSize | 分页 Question，无答案与解析 |
| PUT /study/practice-sessions/{sessionId}/answers/{questionId} | 登录 | `{selectedOptions:["C"],textAnswer?,elapsedSeconds:32,revision:0}` | 练习返回 AnswerResult；考试仅返回 `{saved:true,revision}` |
| POST /study/practice-sessions/{sessionId}/finish | 登录 | 无 | `{id,status,answeredCount,total,correctCount,pendingReviewCount,score,maxScore,accuracy,studySeconds}` |
| GET /study/practice-sessions/{sessionId}/results/{questionId} | 登录 | 无 | AnswerResult，未答练习或未交考试返回 409 |
| GET /study/practice-sessions | 登录 | query categoryId,subjectId,status,page,pageSize | 会话分页，用于恢复进度/历史 |

mode=CHAPTER/DAILY/WRONG/FAVORITE/PAST_PAPER/MOCK。CHAPTER 必须提供 chapterId；PAST_PAPER/MOCK 必须提供相符种类 paperId；其他模式拒绝不适用的 ID。limit 默认 20、范围 1～100；完整试卷忽略 limit 并拒绝用户传入。DAILY 固定一题；空题集返回 409 NO_QUESTIONS。试卷模式使用考试规则，其他为逐题练习。重练创建新会话，不覆盖历史；恢复使用旧 sessionId。

Question：`{id,type,titleHtml,materialHtml,options:[{key,textHtml}],difficulty,knowledgeNodes:[{id,title}],favorite}`；type=SINGLE/MULTIPLE/TRUE_FALSE/SUBJECTIVE。导入时将来源选项/答案规范化；无法识别或缺少答案的客观题不可用于判分，返回准备中。

AnswerResult：`{questionId,selectedOptions,textAnswer,correctOptions,analysisHtml,verdict,score,elapsedSeconds,statistics:{attemptCount,correctCount,accuracy},note}`。verdict=CORRECT/WRONG/PENDING_REVIEW。客观题答案集合去重排序后精确匹配；单选仅一个合法选项，多选非空且不得含未知选项。判断题选项统一 T/F。主观题仅展示参考答案，不伪造自动判分，verdict=PENDING_REVIEW、score=null。案例题保留材料关联，子题独立判分。

创建与交卷要求 `Idempotency-Key`（UUID），按用户+路由存 24 小时，同 key 不同 body 返回 409。练习一题在同会话只允许提交一次，相同请求返回原结果，不同答案返回 409；重练走新会话。考试草稿可修改，用 revision 乐观锁（冲突 409），交卷后禁止修改。提交须验证用户归属、会话题目成员、未结束、未过期。找不到与越权统一 404。

会话保存题目版本、顺序、选项、答案、分值快照；后续题库修订不能改变已作答结果。练习提交在单一事务内保存答案、追加历史、更新错题与统计；考试在交卷事务内一次结算，重试不重复计数。考试限时由试卷配置并以服务端时间为准，到期冻结草稿并幂等交卷；定时任务和读取入口均可触发。练习会话 24 小时过期，已提交记录保留。

elapsedSeconds 为客户端体验数据，0～86400，服务端限于会话实际耗时；统计是学习估计时长，不作为考试资格或奖励依据。试卷分值来自已核验题目配置，不按未知总分推测；存在待评主观题时总成绩为 null，另返回已判部分分数。

## 5. 每日一题、历年试题、模拟测试

| 方法与路径 | 权限 | 请求 | data |
|---|---|---|---|
| GET /study/daily-question | 公开 | query categoryId,subjectId | `{date,available,questionId,answered,streakDays}`，不返回答案 |
| GET /study/papers | 公开 | query categoryId,subjectId,kind,year?,page,pageSize | 试卷分页 |
| GET /study/papers/{paperId} | 公开 | 无 | `{id,title,kind,year,questionCount,durationSeconds,totalScore,availability,latestSessionId}` |

kind=PAST_PAPER/MOCK；列表项含详情字段与 completed，游客用户字段为 null。source_type/OTHER 不能自动等价模拟试卷，需显式审核映射；未确认的 OTHER 不发布。每日题按日期+考种+科目唯一持久化分配，已分配不可随请求随机变化，开始时从服务器取当天配置。连续天数为包含今天或昨天的最近连续答题日期；历史日期不允许补签。每日完成以第一次有效提交为准，重练不增加打卡天数。

## 6. 错题、收藏、笔记

| 方法与路径 | 权限 | 请求 | data |
|---|---|---|---|
| GET /study/wrong-questions | 登录 | query categoryId,subjectId,page,pageSize | 分页 `{questionId,titleHtml,type,wrongCount,lastWrongAt}` |
| DELETE /study/wrong-questions/{questionId} | 登录 | 无 | null，仅移出当前错题集，保留历史 |
| GET /study/favorites | 登录 | query categoryId,subjectId,page,pageSize | 分页 `{questionId,titleHtml,type,createdAt}` |
| PUT /study/favorites/{questionId} | 登录 | 无 | `{questionId,favorite:true}` |
| DELETE /study/favorites/{questionId} | 登录 | 无 | `{questionId,favorite:false}` |
| GET /study/notes | 登录 | query categoryId,subjectId,page,pageSize | 分页 `{questionId,content,version,updatedAt}` |
| GET /study/notes/{questionId} | 登录 | 无 | `{questionId,content,version,updatedAt}`，无笔记 content="",version=0 |
| PUT /study/notes/{questionId} | 登录 | `{content,version}` | 更新后的笔记，content 1～5000 字符 |
| DELETE /study/notes/{questionId} | 登录 | query version | null，版本冲突返回 409 |

收藏 PUT/DELETE 幂等。答错自动加入错题集；后续答对不自动删除，用户手动移出，后续再错重新进入。错题集与收藏重练均通过 practice-sessions 创建，服务端按所属用户筛选。笔记采用版本控制避免多设备覆盖。原题下架仍保留历史结果，收藏列表标注 unavailable，不能新开练习。

统计口径：attemptCount 为实际已结算提交次数，correctCount 为其中完全正确次数，accuracy=correctCount/已判客观题次数，范围 0～1，分母为零返回 null。uniqueAnsweredCount 为至少一次有效提交的题目去重数；章节跨关联不能重复累计。试卷 completedCount 按交卷试卷去重；连续天数只算每日一题模块。主观题不计入客观正确率。

## 7. 持久化设计

复用 highso_subject、highso_chapter、highso_chapter_question、highso_practice_question、highso_paper、highso_paper_question、highso_question；不使用 raw_json 或来源账号快照作为用户进度，不向前端暴露它们。

新增表的建议字段与约束如下（逻辑模型，实施时转换为带迁移版本的 DDL）：

| 表 | 核心字段 | 关键约束/索引 |
|---|---|---|
| app_user | id,appid,openid,unionid,nickname,avatar_url,created_at | UNIQUE(appid,openid) |
| user_consent | id,user_id,terms_version,privacy_version,accepted_at | INDEX(user_id,accepted_at) |
| auth_session | id,user_id,access_hash,refresh_hash,access_expires_at,refresh_expires_at,revoked_at,family_id | UNIQUE(access_hash), UNIQUE(refresh_hash) |
| consumed_refresh_token | token_hash,family_id,expires_at | PRIMARY KEY(token_hash)，保留到原有效期检测重放 |
| user_study_preference | user_id,category_id,subject_id | PRIMARY KEY(user_id) |
| user_exam_category | user_id,category_id | PRIMARY KEY(user_id,category_id) |
| study_session | id,user_id,mode,category_id,subject_id,chapter_id,paper_id,status,started_at,expires_at,finished_at | INDEX(user_id,started_at,id) |
| study_session_question | session_id,question_id,position,question_snapshot,answer_snapshot,score_rule | UNIQUE(session_id,question_id), UNIQUE(session_id,position) |
| study_answer | session_id,question_id,selected_options,text_answer,verdict,score,elapsed_seconds,revision,submitted_at | PRIMARY KEY(session_id,question_id) |
| user_question_state | user_id,question_id,attempt_count,correct_count,wrong_count,in_wrong_set,last_wrong_at | PRIMARY KEY(user_id,question_id) |
| user_question_favorite | user_id,question_id,created_at | PRIMARY KEY(user_id,question_id) |
| user_question_note | user_id,question_id,content,version,updated_at | PRIMARY KEY(user_id,question_id) |
| user_knowledge_progress | user_id,node_id,completed,completed_at | PRIMARY KEY(user_id,node_id) |
| daily_question | date,category_id,subject_id,question_id | UNIQUE(date,category_id,subject_id) |
| user_daily_completion | user_id,date,category_id,subject_id,session_id | UNIQUE(user_id,date,category_id,subject_id) |
| api_idempotency | user_id,route,key,request_hash,response_json,expires_at | UNIQUE(user_id,route,key) |
| paper_publication | paper_id,kind,duration_seconds,status,scoring_version | PRIMARY KEY(paper_id) |

用户、会话与用户业务表应加外键。question_id 为跨表逻辑引用，服务层验证；后续可增加统一题目注册表实现物理外键。题目快照仅在受权限保护的结果接口返回答案。统计初版从已结算记录聚合，规模增长后建立可重算汇总，不维护无法核对的独立计数。持久化不能用 JVM 内存 Map 替代。

## 8. 错误与联调验收

400 VALIDATION_ERROR / WECHAT_CODE_INVALID；401 UNAUTHORIZED / TOKEN_EXPIRED；404 NOT_FOUND；409 AGREEMENT_UPDATED / REVISION_CONFLICT / SESSION_FINISHED / NO_QUESTIONS / ANSWER_NOT_AVAILABLE / IDEMPOTENCY_CONFLICT；429 RATE_LIMITED；503 AUTH_NOT_CONFIGURED / WECHAT_UNAVAILABLE；500 INTERNAL_ERROR。错误不包含 SQL、密钥或原始微信响应。

实现验收必须覆盖：游客浏览与写入拒绝；协议未同意；无效/重复 code；微信超时；并发首次登录唯一用户；刷新轮换与重放撤销；注销立即生效；跨用户会话与笔记越权；考种科目不匹配；答题前不泄露答案；双击提交不重复计数；多选乱序与未知选项；主观题待评；考试草稿并发冲突及超时交卷；错题重入；多设备笔记冲突；每日上海零点边界；章节多关联去重；缺题、未知题型和未核验模拟试卷不可发布。

联调顺序：配置数据源并完成表迁移 → 微信沙箱/真实小程序 code 联调 → 目录与题库规范化 → 练习提交与解析 → 收藏笔记错题 → 试卷与统计。当前项目只有 Web/Validation/Actuator 骨架，实施还需 JDBC/MyBatis 或 JPA、数据库驱动和事务管理；本设计不声称接口已能调用。

### 收藏夹目录（2026-12-02）

`GET /api/v1/study/favorites/chapters?categoryId=1&subjectId=2&parentId=xxx`，必须登录。
省略 parentId 获取根节点；返回当前用户在当前考种科目下有可用收藏题的直接子节点。
响应：`{success:true,data:{items:[{id:"section-id",parentId:"chapter-id",name:"第二节 建筑防火间距",nodeType:"SECTION",favoriteCount:2,hasChildren:false}]},message:"OK"}`。
favoriteCount 为当前节点及后代可用收藏题的去重数量，不能累加父子题数；同题关联不同分支时各分支均可包含该题。
SECTION 强制 hasChildren=false，请勿继续展开；其更深层题目仍纳入该节题数及练习范围。空目录返回 items=[]。目录遵循真实父子关系，不根据名称猜层级。
点击节点练习：POST /api/v1/study/practice-sessions，body 为 `{categoryId:"1",subjectId:"2",mode:"FAVORITE",chapterId:"节点ID",limit:20}`，需要 Bearer token 和 UUID Idempotency-Key。chapterId 可选，省略练习当前科目全部收藏；传入时限定当前节点及后代。limit 默认20、最大100；无题返回 NO_QUESTIONS。
收藏变更后重新加载已展开目录；所有缓存按用户、考种、科目隔离。科目 tab 使用科目接口，不硬编码“三合一”。普通收藏题目列表保持原响应。暂未提供批量清空收藏接口。

### 会话答题卡（2026-12-02）

GET `/api/v1/study/practice-sessions/{sessionId}/answer-card`，必须 Bearer 登录，仅本人可访问。
返回 data：`{sessionId,status,total,answeredCount,counts:{CORRECT,WRONG,UNANSWERED,PENDING_REVIEW,ANSWERED},items:[{questionId,index,number,type,status}]}`。
index 从0开始，number 从1开始，items 按本次会话题目顺序完整返回。章节客观题状态为 CORRECT（绿）、WRONG（红）、UNANSWERED（空心）；主观题提交后 PENDING_REVIEW（待评），不可算错。考试未交卷仅返回 ANSWERED，不泄露判题。
章节答案 PUT /practice-sessions/{id}/answers/{questionId} 成功后即持久化到个人会话和答题记录，无需等待 finish；未提交的本地选项不属于已答。答题卡按本次会话统计，不合并其他轮次历史。重新打开应复用 sessionId，创建新会话则全部未答。会话过期后可回看，不能继续提交。
跳题按 index 定位题目列表分页：page=floor(index/pageSize)+1。已答题解析通过 results/{questionId} 查询。完成练习调用 POST finish 并携带 UUID Idempotency-Key；允许留空，未答仍为 UNANSWERED。现有实现不支持部分答对状态，也不保存未提交草稿。入口可置于收藏按钮旁。答题卡不保存用户最后浏览位置。

### 错题集目录与目录练习

`GET /api/v1/study/wrong-questions/chapters`（必须登录），必填 `categoryId、subjectId`，可选 `parentId`；不传返回根目录，传入返回直接子目录。
返回 `data.items`，每项包含 `id、parentId、name、nodeType、wrongCount、hasChildren`。仅展示当前用户有可练习错题的目录，`wrongCount` 为当前目录及后代的去重错题数，不是答错次数；同一题挂载多个目录时在父目录只计一次。节（`SECTION`）的 `hasChildren=false`，查询节的子目录返回空列表。

`POST /api/v1/study/practice-sessions` 支持 `mode: "WRONG"` 搭配可选 `chapterId`，限定当前篇、章或节及其后代的错题；不传则按科目选题。目录须属于请求科目，无可练习错题返回 `409 NO_QUESTIONS`。其余鉴权、幂等和 `limit` 规则不变。
