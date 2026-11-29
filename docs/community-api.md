# 社区动态接口

基础路径 `/api/v1/community/posts`，返回沿用 `{success,data,message}` 包装。写操作要求 `Authorization: Bearer <accessToken>`；列表和详情允许游客读取，传入 token 时返回当前用户点赞状态。

| 方法 | 路径（相对基础路径） | 用途 |
| --- | --- | --- |
| GET | 空 | 最新动态，page 默认 1，pageSize 默认 20、最大 100 |
| POST | 空 | 发布，JSON：content（最多 5000 字，文字和图片至少一项）、tags（可选，最多五个，每个 1–20 字） |
| GET | /{id} | 动态详情 |
| DELETE | /{id} | 作者删除动态，同时删除评论和点赞 |
| PUT | /{id}/like | 点赞，重复调用不会重复计数 |
| DELETE | /{id}/like | 取消点赞，幂等 |
| GET | /{id}/comments | 评论分页，参数同动态列表，按发布时间升序 |
| POST | /{id}/comments | 评论，JSON：content（1–1000 字） |

分页 data 包含 items、total、page、pageSize。动态包含 id、userId、content、tags、createdAt、author、commentCount、likeCount、liked、previewComments（最早两条评论）。author 仅含 id、nickname、avatarUrl、examCategoryIds，分类名称由已有分类接口映射。时间为 UTC ISO-8601，客户端计算“几分钟前”。评论包含 id、postId、userId、content、createdAt、author。

401 表示需要登录，403 表示无删除权限，404 表示动态不存在，400 表示参数不合法。内容按纯文本展示。

沿用 app_document 持久化，无需新增表。当前推荐列表按最新发布时间排列，未实现个性化推荐；私信、附近考友不在本次范围。当前文档存储方式全量读取后分页，适合初期数据量，规模扩大前需要改为数据库分页及聚合查询。

## 评论回复（最多一级）

继续使用 `POST /api/v1/community/posts/{id}/comments`。不传 `parentCommentId` 或传 null 表示主评论；回复主评论时传其 ID：

```json
{"content":"一起加油！","parentCommentId":"主评论ID"}
```

仅允许回复同一动态下的主评论。回复二级评论返回 HTTP 400、code `COMMENT_REPLY_DEPTH_EXCEEDED`；目标不存在或属于其他动态返回 404。parentCommentId 类型不合法或为空字符串返回 400。

评论返回新增 `parentCommentId`（主评论为 null）和 `canReply`（主评论 true、回复 false）。历史评论视为主评论。评论分页仍为按时间升序的扁平列表，包含主评论和回复，客户端根据 parentCommentId 关联展示，父评论可能位于其他页；total 和动态 commentCount 均包含回复。previewComments 也沿用最早两条评论规则。

发布动态仅需正文，例如 `{"content":"今天完成一章"}`，tags 可选。不再要求或保存 title；旧动态中已有的标题字段保留兼容，前端无需展示。图片支持见下方图片上传说明。

## 图片上传（已实现）

`POST /api/v1/community/images`，携带 Bearer token，使用 multipart/form-data，文件字段名 `file`。支持实际内容为 JPEG/PNG、单张不超过 5 MB、最多 2000 万像素。返回 data：`{id,url,width,height}`。url 为 `/api/v1/community/images/{id}` 相对路径，客户端需拼接服务器 origin（例如 http://localhost:8080），不是带 /api/v1 的 baseUrl。图片读取无需登录。

动态发布可传 `imageIds`（最多 9 张）；评论和回复可传 `imageIds`（最多 3 张）。例如 `{"content":"我的笔记","imageIds":["上传返回的id"]}`。允许纯图片，文字和图片不可同时为空；图片必须属于发布用户且不可重复。查询返回 images 数组，历史记录默认空数组。二级评论依然不能被回复。

图片保存至本机 data/community-images，部署时须持久化该目录；可通过 app.image-directory 配置。当前未实现未引用图片清理或对象存储。
