# 智慧医疗问诊预约系统（Smart Medical）

包含三个模块：
- `smart_medical_system`：Java 后端（Spring Boot 3.4 + JDK 17 + MySQL 8 + Redis）
- `smart_medical_agent`：Python 智能导诊 Agent（FastAPI + Python 3.13 + uv）
- `smart_medical_vue3`：Vue 3 前端（Vite 7 + Node.js >= 20.19 / 22）

---

## 新电脑 / 公司电脑快速启动指南

### 1. 克隆项目

```bash
git clone https://github.com/Peakmiy/smart_medical.git
cd smart_medical
```

### 2. 用 Docker 一键启动 MySQL + Redis（自动建表并导入测试数据）

```bash
docker compose up -d
```

- MySQL：`localhost:3306`（账号 `root`，密码 `123456`，首次启动会自动执行 `init.sql` 和 `test_data.sql`）
- Redis：`localhost:6379`（密码 `123321`）
- 若本地 `3306` 或 `6379` 端口被占用，可启动时指定端口，例如：`MYSQL_PORT=3307 REDIS_PORT=6380 docker compose up -d`（并同步修改 `application-local.yml`）。
- 若需重置数据库重新导入 SQL，执行：`docker compose down -v && docker compose up -d`。

### 3. 复制本地配置文件（均已被 `.gitignore` 忽略，不会互相覆盖）

1. **Java 后端**：复制 `smart_medical_system/src/main/resources/application-local.yml.example` 为 `application-local.yml`（默认指向 Docker 的 `localhost:3306` 和 `localhost:6379`）。
2. **Python Agent**：复制 `smart_medical_agent/.env.example` 为 `.env`，填入 `DEEPSEEK_API_KEY` 和 `TAVILY_API_KEY`。
3. **Vue 前端**：复制 `smart_medical_vue3/.env.example` 为 `.env`。

### 4. 启动三端服务

- **Java 后端（JDK 17，端口 8080）**：在 IntelliJ IDEA 中将 Project SDK 设为 JDK 17 后运行 `SmartMedicalSystemApplication`（或执行 `./mvnw spring-boot:run`）。
- **Python Agent（Python 3.13，端口 8001）**：
  ```bash
  cd smart_medical_agent
  uv sync
  uv run python -m app.main
  ```
- **Vue 3 前端（Node 22，端口 5173）**：
  ```bash
  cd smart_medical_vue3
  npm ci
  npm run dev
  ```
