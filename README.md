# 智慧医疗问诊预约系统（Smart Medical）

包含三个模块：
- `smart_medical_system`：Java 后端（Spring Boot 3.4 + JDK 17 + MySQL 8 + Redis）
- `smart_medical_agent`：Python 智能导诊 Agent（FastAPI + Python 3.13 + uv）
- `smart_medical_vue3`：Vue 3 前端（Vite 7 + Node.js >= 20.19 / 22）

---

## 快速启动指南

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
2. **Python Agent**：复制 `smart_medical_agent/.env.example` 为 `.env`，填入 `DEEPSEEK_API_KEY`、`EMBEDDING_API_KEY`（阿里云百炼 DashScope Key，用于 RAG 向量化与检索）和 `TAVILY_API_KEY`（联网科普兜底）。
3. **Vue 前端**：复制 `smart_medical_vue3/.env.example` 为 `.env`。

### 4. 启动三端服务

- **Java 后端（JDK 17，端口 8080）**：在 IntelliJ IDEA 中将 Project SDK 设为 JDK 17 后运行 `SmartMedicalSystemApplication`（或执行 `./mvnw spring-boot:run`）。
  - 首次启动若 `knowledge_document` 表为空，后端会自动导入内置的 16 篇院内医疗种子知识文档（覆盖 18 科室分诊红旗、40 种院内药品说明书及本院挂号/退号/检查/取药规则）。
  - 老数据库升级请先执行 `smart_medical_system/src/main/resources/db/migration_rag_knowledge.sql`。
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

### 5. 初始化 RAG 向量库与运行评测实验

1. 登录管理后台（`/admin/login`）进入 **「知识库管理」**，点击 **「全量重建向量索引」** 即可将内置 16 篇知识文档切分并向量化写入本地 Chroma（`smart_medical_agent/db/chroma/`），并可在页面内上传 `.md/.txt/.pdf` 或在线测试检索命中效果。
2. 运行 RAG 评测脚本（30 题标准集，输出 `Recall@K`、`MRR`、平均耗时及无/有 RAG 对比报告）：
   ```bash
   cd smart_medical_agent
   uv run python eval/run_rag_eval.py --mode retrieval
   # 运行无 RAG vs. 有 RAG 生成对比实验：
   uv run python eval/run_rag_eval.py --mode compare --limit 10
   ```
