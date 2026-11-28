# 本项目部署说明

工作流已放在 `.github/workflows/deploy.yml`，推送 main 或手动运行触发发布。

- 服务名：xin-pi-zhi-backend
- 部署目录：/www/wwwroot/xin-pi-zhi-backend
- Java：21，绝对路径见 project.conf（使用独立路径，不依赖默认 java）
- 应用端口：8082
- 健康检查：/actuator/health
- 构建产物：target/app.jar
- 日志：/www/wwwroot/xin-pi-zhi-backend/logs/backend.log

## 服务器首次初始化

从项目根目录上传部署文件：

```bash
scp -r templates/java-deploy root@124.222.78.245:/tmp/xin-pi-zhi-backend-setup
ssh root@124.222.78.245
bash /tmp/xin-pi-zhi-backend-setup/setup.sh
vi /etc/java-apps/xin-pi-zhi-backend.env
```

默认使用独立持久化 H2 数据库，位于 data/learning；如需 MySQL，请配置 DB_URL、DB_USER、DB_PASSWORD。微信登录需填写 WECHAT_APP_SECRET。题库文件放在 data/catalog.local.json。
初始化不会覆盖已有 env，也不会启动或重启服务。发布脚本管理 systemd 服务，不要在宝塔重复启动同一个 JAR。

## GitHub Environment

创建 production，限制部署分支 main，添加以下 Environment secrets：

| 名称 | 值 |
| --- | --- |
| SSH_HOST | 124.222.78.245 |
| SSH_PORT | 22 |
| SSH_USER | root |
| SSH_PRIVATE_KEY | 已授权 SSH 私钥完整内容 |
| SSH_KNOWN_HOSTS | 已核验的服务器 known_hosts 记录 |

应用密钥保存在服务器 env，不提交到仓库。Environment variables 无需添加。

## 排查

```bash
systemctl status xin-pi-zhi-backend --no-pager
journalctl -u xin-pi-zhi-backend -n 80 --no-pager
curl --fail http://127.0.0.1:8082/actuator/health
```

发布失败会尝试恢复上一份 JAR；不会回滚数据库变更。域名代理的上游应指向 127.0.0.1:8082。
