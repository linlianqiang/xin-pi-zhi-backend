# 新知职后端

面向注册安全工程师、一级消防工程师等职业资格备考与交流社区的小程序后端 API。

## 技术栈

- Java 21
- Spring Boot 3.4
- Maven
- Spring Web、Bean Validation、Actuator

## 本地运行

需要安装 JDK 21 和 Maven 3.6.3 或更高版本。

```bash
mvn spring-boot:run
```

健康检查：`GET http://localhost:8080/api/v1/health`

Actuator 健康状态：`GET http://localhost:8080/actuator/health`

运行测试：

```bash
mvn test
```

## 代码分层

- `api`: HTTP 控制器、请求/响应 DTO、全局异常处理
- `application`: 应用服务和用例编排
- `domain`: 社区业务模型与规则
- `infrastructure`: 数据持久化及外部服务适配
- `config`: Spring 配置

已实现微信会话授权及学习 API，使用 JDBC 持久化，默认 H2、支持 MySQL。启动、题库同步及小程序调用见 [联调指南](docs/miniprogram-integration.md)，契约见 [接口设计](docs/learning-api-design.md)。
## 题库数据浏览器

打开 `tools/data-explorer/index.html` 可导入浏览器导出的 JSON 快照。
实时读取数据库：安装 `python3 -m pip install pymysql`，配置与导入脚本相同的
`DB_HOST`、`DB_PORT`（默认 3306）、`DB_USER`、`DB_PASSWORD`、`DB_NAME` 环境变量，运行：

```bash
python3 tools/data-explorer/server.py
```

访问 http://localhost:8090 。从科目进入章节或试卷，点击题目查看选项、答案和解析。
“数据表与关系”列出当前数据库所有表、字段和实际外键，并解释业务关联。
服务只读数据库，仅监听本机；不导出原始账号快照和 raw_json。
当前一次加载全部已导入题库，适合本地查看；大量题目时加载会较慢。
源 HTML 按纯文本展示，不执行其中的脚本；图片和公式排版不保留。

浏览器也支持独立的本地配置：复制 `tools/data-explorer/db.example.json` 为同目录
`db.local.json` 并填写实际连接信息（已被 `.gitignore` 排除）。环境变量优先于文件。
当前环境已准备好独立 Python 环境，运行 `tools/data-explorer/start.sh` 即可启动。
新环境先在该目录执行 `python3 -m venv .venv` 和
`.venv/bin/pip install -r requirements.txt`。

## 部署

见 [部署说明](templates/java-deploy/README.md)。推送 main 自动构建、测试并部署至 production 环境，服务端口为 8082。
