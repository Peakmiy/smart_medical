<template>
  <div class="admin-knowledge-page">
    <div class="page-head">
      <div>
        <h2>RAG 医疗知识库管理</h2>
        <p class="page-sub">
          统一治理临床分诊红旗指南、院内药品说明书与本院就医规则；MySQL 托管元数据与原文，实时同步至 Chroma 向量库供 AI 导诊检索溯源
        </p>
      </div>
      <div class="head-actions">
        <el-button plain :loading="seeding" @click="onImportSeed">
          导入内置种子库
        </el-button>
        <el-button type="primary" :loading="rebuilding" @click="onRebuildAll">
          全量重建向量索引
        </el-button>
      </div>
    </div>

    <!-- 顶部统计概览 -->
    <div class="stats-grid" v-loading="loadingStats">
      <div class="stat-card">
        <div class="stat-label">知识文档总数</div>
        <div class="stat-value">{{ stats.totalDocuments ?? 0 }}</div>
        <div class="stat-meta">
          <span>启用 {{ stats.enabledDocuments ?? 0 }} 篇</span>
          <span>·</span>
          <span>分诊 {{ stats.categoryCounts?.TRIAGE_GUIDE ?? 0 }} / 药品 {{ stats.categoryCounts?.DRUG_MANUAL ?? 0 }} / 就医 {{ stats.categoryCounts?.HOSPITAL_GUIDE ?? 0 }}</span>
        </div>
      </div>

      <div class="stat-card">
        <div class="stat-label">Chroma 向量切片数</div>
        <div class="stat-value">
          {{ stats.vectorStore?.total_chunks ?? stats.totalChunksInDb ?? 0 }}
        </div>
        <div class="stat-meta">
          <span>模型：{{ stats.vectorStore?.embedding_model || 'text-embedding-v3' }}</span>
        </div>
      </div>

      <div class="stat-card">
        <div class="stat-label">索引同步状态</div>
        <div class="stat-badges">
          <el-tag type="success" effect="light">已索引 {{ stats.indexedDocuments ?? 0 }}</el-tag>
          <el-tag type="warning" effect="light">待索引 {{ stats.pendingDocuments ?? 0 }}</el-tag>
          <el-tag v-if="(stats.failedDocuments ?? 0) > 0" type="danger" effect="light">
            失败 {{ stats.failedDocuments }}
          </el-tag>
        </div>
        <div class="stat-meta">
          <span>停用文档会自动从向量库移除</span>
        </div>
      </div>

      <div class="stat-card">
        <div class="stat-label">向量引擎运行状态</div>
        <div class="engine-row">
          <span
            class="engine-dot"
            :class="{
              ok: stats.agentOnline && stats.vectorStore?.embedding_configured,
              warn: stats.agentOnline && !stats.vectorStore?.embedding_configured,
              err: !stats.agentOnline
            }"
          ></span>
          <span class="engine-text">
            {{
              !stats.agentOnline
                ? 'Python Agent 离线'
                : stats.vectorStore?.embedding_configured
                  ? 'Chroma & 百炼 Embedding 就绪'
                  : '未配置 EMBEDDING_API_KEY'
            }}
          </span>
        </div>
        <div class="stat-meta">
          <span v-if="!stats.agentOnline">请确认 smart_medical_agent (8001) 已启动</span>
          <span v-else-if="!stats.vectorStore?.embedding_configured">请在 smart_medical_agent/.env 配置百炼 Key</span>
          <span v-else>
            默认 Top-{{ stats.vectorStore?.default_top_k ?? 4 }} · 阈值 {{ stats.vectorStore?.default_min_score ?? 0.35 }}
          </span>
        </div>
      </div>
    </div>

    <!-- 导诊两级缓存监控面板 -->
    <div class="cache-panel" v-loading="loadingStats">
      <div class="cache-panel-left">
        <div class="cache-title-row">
          <span
            class="engine-dot"
            :class="{
              ok: stats.agentOnline && stats.triageCache?.enabled && stats.triageCache?.redis_connected,
              warn: stats.agentOnline && stats.triageCache?.enabled && !stats.triageCache?.redis_connected,
              err: !stats.agentOnline || !stats.triageCache
            }"
          ></span>
          <span class="cache-title">AI 导诊两级缓存（L1 Redis 精确 + L2 Chroma 语义）</span>
          <el-tag
            v-if="stats.triageCache"
            :type="stats.triageCache.redis_connected ? 'success' : 'warning'"
            size="small"
            effect="light"
          >
            {{ stats.triageCache.redis_connected ? 'Redis + Chroma 就绪' : 'Redis 降级（仅 L2 语义）' }}
          </el-tag>
          <el-tag v-if="stats.triageCache" type="info" size="small" effect="plain">
            知识版本 v{{ stats.triageCache.kb_version ?? 1 }} · 语义阈值 ≥ {{ stats.triageCache.semantic_threshold ?? 0.93 }}
          </el-tag>
        </div>
        <div class="cache-metrics">
          <div class="cache-metric-item">
            <span class="metric-label">总命中率</span>
            <strong class="metric-val">{{ formatPercent(stats.triageCache?.hit_rate) }}</strong>
            <span class="metric-sub">（命中 {{ stats.triageCache?.total_hits ?? 0 }} / 请求 {{ stats.triageCache?.total_queries ?? 0 }}）</span>
          </div>
          <div class="cache-metric-item">
            <span class="metric-label">L1 精确缓存</span>
            <strong class="metric-val">{{ stats.triageCache?.l1_hits ?? 0 }} 次命中</strong>
            <span class="metric-sub">· 当前 {{ stats.triageCache?.l1_entries ?? 0 }} 条</span>
          </div>
          <div class="cache-metric-item">
            <span class="metric-label">L2 语义缓存</span>
            <strong class="metric-val">{{ stats.triageCache?.l2_hits ?? 0 }} 次命中</strong>
            <span class="metric-sub">· 当前 {{ stats.triageCache?.l2_entries ?? 0 }} 条</span>
          </div>
          <div class="cache-metric-item">
            <span class="metric-label">安全护栏跳过</span>
            <strong class="metric-val">{{ stats.triageCache?.bypassed ?? 0 }} 次</strong>
            <span class="metric-sub">（多轮 / 实时号源 / 危急症 / 特殊人群）</span>
          </div>
        </div>
      </div>
      <div class="cache-panel-actions">
        <el-button size="small" plain :loading="loadingStats" @click="loadStats">
          刷新统计
        </el-button>
        <el-button
          size="small"
          type="danger"
          plain
          :disabled="!stats.agentOnline"
          :loading="clearingCache"
          @click="onClearTriageCache"
        >
          一键清空导诊缓存
        </el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="knowledge-tabs">
      <!-- Tab 1: 文档列表与维护 -->
      <el-tab-pane label="知识文档库" name="documents">
        <div class="toolbar">
          <el-button type="primary" @click="openAdd">新增文档</el-button>
          <el-button type="success" plain @click="openUpload">上传文件 (.md/.txt/.pdf)</el-button>
          <el-input
            v-model="keyword"
            placeholder="搜索标题、来源或正文关键词..."
            style="width: 260px"
            clearable
            @keyup.enter="search"
            @clear="search"
          />
          <el-select
            v-model="categoryFilter"
            placeholder="全部分类"
            clearable
            style="width: 150px"
            @change="search"
          >
            <el-option
              v-for="item in CATEGORY_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
          <el-select
            v-model="indexStatusFilter"
            placeholder="索引状态"
            clearable
            style="width: 130px"
            @change="search"
          >
            <el-option label="已索引" value="INDEXED" />
            <el-option label="待索引" value="PENDING" />
            <el-option label="索引失败" value="FAILED" />
          </el-select>
          <el-select
            v-model="statusFilter"
            placeholder="启用状态"
            clearable
            style="width: 120px"
            @change="search"
          >
            <el-option label="已启用" :value="1" />
            <el-option label="已停用" :value="0" />
          </el-select>
          <el-button plain @click="search">查询</el-button>
        </div>

        <el-table :data="tableData" v-loading="loading" border stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="title" label="文档标题" min-width="220" show-overflow-tooltip />
          <el-table-column label="分类" width="135" align="center">
            <template #default="{ row }">
              <el-tag :type="categoryTagType(row.category)" size="small" effect="light">
                {{ categoryLabel(row.category) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="source" label="来源 / 文件名" min-width="170" show-overflow-tooltip />
          <el-table-column label="切片数" width="85" align="center">
            <template #default="{ row }">
              <span class="mono-num">{{ row.chunkCount ?? 0 }}</span>
            </template>
          </el-table-column>
          <el-table-column label="索引状态" width="115" align="center">
            <template #default="{ row }">
              <el-tooltip
                v-if="row.indexStatus === 'FAILED' && row.indexError"
                :content="row.indexError"
                placement="top"
              >
                <el-tag type="danger" size="small">索引失败</el-tag>
              </el-tooltip>
              <el-tag
                v-else
                :type="row.indexStatus === 'INDEXED' ? 'success' : 'warning'"
                size="small"
              >
                {{ indexStatusLabel(row.indexStatus) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="85" align="center">
            <template #default="{ row }">
              <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                {{ row.status === 1 ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="最近索引时间" width="165">
            <template #default="{ row }">
              {{ formatDateTime(row.lastIndexedTime) || '-' }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="290" fixed="right">
            <template #default="{ row }">
              <el-button size="small" @click="openEdit(row)">编辑</el-button>
              <el-button
                size="small"
                type="primary"
                plain
                :disabled="row.status !== 1"
                :loading="reindexingId === row.id"
                @click="onReindex(row)"
              >
                同步索引
              </el-button>
              <el-button
                size="small"
                :type="row.status === 1 ? 'warning' : 'success'"
                plain
                @click="onToggleStatus(row)"
              >
                {{ row.status === 1 ? '停用' : '启用' }}
              </el-button>
              <el-button size="small" type="danger" plain @click="onDelete(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="pagination-wrap">
          <el-pagination
            v-model:current-page="currentPage"
            v-model:page-size="pageSize"
            :page-sizes="[10, 20, 50]"
            :total="total"
            layout="total, sizes, prev, pager, next, jumper"
            @size-change="loadDocuments"
            @current-change="loadDocuments"
          />
        </div>
      </el-tab-pane>

      <!-- Tab 2: 在线向量检索命中测试 -->
      <el-tab-pane label="检索命中测试" name="search-test">
        <div class="search-test-panel">
          <div class="test-controls">
            <el-input
              v-model="testForm.query"
              placeholder="输入任意患者提问测试向量召回，例如：吃甲硝唑期间能喝酒吗？"
              clearable
              style="flex: 1; min-width: 280px"
              @keyup.enter="runSearchTest"
            />
            <el-select
              v-model="testForm.category"
              placeholder="全部分类"
              clearable
              style="width: 150px"
            >
              <el-option
                v-for="item in CATEGORY_OPTIONS"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
            <div class="param-item">
              <span>Top-K</span>
              <el-input-number v-model="testForm.topK" :min="1" :max="10" size="small" style="width: 90px" />
            </div>
            <div class="param-item">
              <span>阈值</span>
              <el-input-number
                v-model="testForm.minScore"
                :min="0"
                :max="1"
                :step="0.05"
                :precision="2"
                size="small"
                style="width: 100px"
              />
            </div>
            <el-button type="primary" :loading="testingSearch" @click="runSearchTest">
              开始向量检索
            </el-button>
          </div>

          <div class="sample-queries">
            <span class="sample-label">快捷测试题：</span>
            <button
              v-for="(q, idx) in SAMPLE_TEST_QUERIES"
              :key="idx"
              type="button"
              class="sample-chip"
              @click="useSampleQuery(q)"
            >
              {{ q }}
            </button>
          </div>

          <div v-if="testExecuted" class="test-summary">
            <span>
              共命中 <strong>{{ testHits.length }}</strong> 个高相关切片
            </span>
            <span v-if="testLatencyMs !== null">· 检索耗时 {{ testLatencyMs }} ms</span>
          </div>

          <el-empty
            v-if="testExecuted && !testingSearch && !testHits.length"
            description="未命中高于相似度阈值的片段，可尝试调低阈值或先点击「全量重建向量索引」"
          />

          <div v-if="testHits.length" class="hit-list">
            <div v-for="(hit, idx) in testHits" :key="idx" class="hit-card">
              <div class="hit-head">
                <span class="hit-rank">#{{ idx + 1 }}</span>
                <el-tag :type="categoryTagType(hit.category)" size="small" effect="light">
                  {{ hit.category_label || categoryLabel(hit.category) }}
                </el-tag>
                <span class="hit-title">{{ hit.title }}</span>
                <span v-if="hit.section" class="hit-section">· {{ hit.section }}</span>
                <span class="hit-score">
                  余弦相似度 {{ (Number(hit.score || 0) * 100).toFixed(1) }}%
                </span>
              </div>
              <pre class="hit-content">{{ hit.content }}</pre>
            </div>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 新增 / 编辑知识文档弹窗 -->
    <el-dialog
      v-model="showForm"
      :title="editingId ? '编辑知识文档（保存后自动同步向量库）' : '新增知识文档（保存后自动同步向量库）'"
      width="760px"
      append-to-body
    >
      <el-form :model="form" label-width="92px">
        <el-form-item label="文档标题" required>
          <el-input v-model="form.title" maxlength="200" show-word-limit placeholder="请输入清晰的知识文档标题" />
        </el-form-item>
        <el-form-item label="所属分类" required>
          <el-select v-model="form.category" style="width: 240px">
            <el-option
              v-for="item in CATEGORY_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="来源标识">
          <el-input v-model="form.source" maxlength="200" placeholder="如：院内医务科2026版指南 / 药品说明书" />
        </el-form-item>
        <el-form-item label="启用状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用（参与 AI 检索）</el-radio>
            <el-radio :value="0">停用（从向量库移除）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="文档正文" required>
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="14"
            placeholder="推荐使用 Markdown 标题（# / ##）分段，系统将按标题智能切分并保留上下文路径..."
          />
          <div class="char-hint">当前字数：{{ form.content.length }} 字符</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showForm = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">保存并同步索引</el-button>
      </template>
    </el-dialog>

    <!-- 上传文件弹窗 -->
    <el-dialog v-model="showUpload" title="上传知识库文件（支持 .md / .txt / .pdf）" width="520px" append-to-body>
      <el-form :model="uploadForm" label-width="92px">
        <el-form-item label="所属分类" required>
          <el-select v-model="uploadForm.category" style="width: 100%">
            <el-option
              v-for="item in CATEGORY_OPTIONS"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="自定义标题">
          <el-input v-model="uploadForm.title" placeholder="留空将自动从文件名或正文一级标题提取" />
        </el-form-item>
        <el-form-item label="选择文件" required>
          <el-upload
            ref="uploadRef"
            :auto-upload="false"
            :limit="1"
            accept=".md,.txt,.pdf"
            :on-change="handleFileChange"
            :on-remove="handleFileRemove"
            style="width: 100%"
          >
            <el-button plain>选择本地 .md / .txt / .pdf 文件</el-button>
            <template #tip>
              <div class="el-upload__tip">
                单文件不超过 5MB；PDF 文件将自动提取文本内容并向量化入库
              </div>
            </template>
          </el-upload>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showUpload = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="submitUpload">上传并向量化入库</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { showApiError } from '@/api'
import { adminApi } from '@/api/admin'

const CATEGORY_OPTIONS = [
  { value: 'TRIAGE_GUIDE', label: '临床分诊指南' },
  { value: 'DRUG_MANUAL', label: '院内药品说明书' },
  { value: 'HOSPITAL_GUIDE', label: '本院就医指南' }
]

const SAMPLE_TEST_QUERIES = [
  '吃甲硝唑期间能喝酒吗？需要注意什么？',
  '突发剧烈胸痛大汗淋漓怎么办？',
  '做幽门螺杆菌呼气试验和胃镜前需要停药和空腹多久？',
  '挂号后超过15分钟没付款会怎样？已支付的怎么退号？',
  '左甲状腺素钠片能和牛奶豆浆一起吃吗？'
]

const activeTab = ref('documents')
const stats = ref<any>({})
const loadingStats = ref(false)

const tableData = ref<any[]>([])
const loading = ref(false)
const keyword = ref('')
const categoryFilter = ref<string | undefined>(undefined)
const indexStatusFilter = ref<string | undefined>(undefined)
const statusFilter = ref<number | undefined>(undefined)
const currentPage = ref(1)
const pageSize = ref(10)
const total = ref(0)

const rebuilding = ref(false)
const seeding = ref(false)
const clearingCache = ref(false)
const reindexingId = ref<number | null>(null)

const showForm = ref(false)
const editingId = ref<number | null>(null)
const submitting = ref(false)
const form = ref({
  title: '',
  category: 'TRIAGE_GUIDE',
  source: '',
  content: '',
  status: 1
})

const showUpload = ref(false)
const uploading = ref(false)
const uploadRef = ref<any>(null)
const selectedFile = ref<File | null>(null)
const uploadForm = ref({
  category: 'HOSPITAL_GUIDE',
  title: ''
})

const testForm = ref({
  query: '',
  category: undefined as string | undefined,
  topK: 4,
  minScore: 0.35
})
const testingSearch = ref(false)
const testExecuted = ref(false)
const testLatencyMs = ref<number | null>(null)
const testHits = ref<any[]>([])

function categoryLabel(code?: string) {
  return CATEGORY_OPTIONS.find(c => c.value === code)?.label || code || '-'
}

function categoryTagType(code?: string): 'danger' | 'warning' | 'primary' | 'info' {
  if (code === 'TRIAGE_GUIDE') return 'danger'
  if (code === 'DRUG_MANUAL') return 'warning'
  if (code === 'HOSPITAL_GUIDE') return 'primary'
  return 'info'
}

function indexStatusLabel(status?: string) {
  if (status === 'INDEXED') return '已索引'
  if (status === 'FAILED') return '索引失败'
  return '待索引'
}

function formatDateTime(val?: string) {
  if (!val) return ''
  return val.replace('T', ' ').slice(0, 19)
}

function formatPercent(val?: number | null) {
  if (typeof val !== 'number' || Number.isNaN(val)) return '0.0%'
  return `${(val * 100).toFixed(1)}%`
}

async function onClearTriageCache() {
  try {
    await ElMessageBox.confirm(
      '将清空全部 L1 Redis 精确缓存与 L2 Chroma 语义缓存，并递增知识库版本号。确认继续吗？',
      '清空导诊缓存',
      { confirmButtonText: '确认清空', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }

  clearingCache.value = true
  try {
    const res: any = await adminApi.clearTriageCache()
    const data = res?.data ?? res ?? {}
    ElMessage.success(
      `导诊缓存已清空（L1 ${data.cleared_l1 ?? 0} 条，L2 ${data.cleared_l2 ?? 0} 条，当前版本 v${data.kb_version ?? ''}）`
    )
    await loadStats()
  } catch (e) {
    showApiError(e, '清空导诊缓存失败')
  } finally {
    clearingCache.value = false
  }
}

async function loadStats() {
  loadingStats.value = true
  try {
    const res: any = await adminApi.getKnowledgeStats()
    stats.value = res?.data ?? res ?? {}
  } catch (e) {
    showApiError(e, '加载知识库状态失败')
  } finally {
    loadingStats.value = false
  }
}

async function loadDocuments() {
  loading.value = true
  try {
    const params: any = { page: currentPage.value, size: pageSize.value }
    if (keyword.value.trim()) params.keyword = keyword.value.trim()
    if (categoryFilter.value) params.category = categoryFilter.value
    if (indexStatusFilter.value) params.indexStatus = indexStatusFilter.value
    if (statusFilter.value !== undefined && statusFilter.value !== null) params.status = statusFilter.value

    const res: any = await adminApi.getKnowledgeDocuments(params)
    const data = res?.data ?? res
    tableData.value = data?.records || []
    total.value = data?.total || 0
  } catch (e) {
    showApiError(e, '加载知识文档列表失败')
  } finally {
    loading.value = false
  }
}

function search() {
  currentPage.value = 1
  loadDocuments()
}

function openAdd() {
  editingId.value = null
  form.value = {
    title: '',
    category: 'HOSPITAL_GUIDE',
    source: '',
    content: '',
    status: 1
  }
  showForm.value = true
}

async function openEdit(row: any) {
  try {
    const res: any = await adminApi.getKnowledgeDocument(row.id)
    const doc = res?.data ?? res
    editingId.value = doc.id
    form.value = {
      title: doc.title || '',
      category: doc.category || 'HOSPITAL_GUIDE',
      source: doc.source || '',
      content: doc.content || '',
      status: doc.status ?? 1
    }
    showForm.value = true
  } catch (e) {
    showApiError(e, '加载文档详情失败')
  }
}

async function submitForm() {
  if (!form.value.title.trim()) {
    ElMessage.warning('请输入文档标题')
    return
  }
  if (!form.value.content.trim()) {
    ElMessage.warning('请输入文档正文')
    return
  }
  submitting.value = true
  try {
    let res: any
    if (editingId.value) {
      res = await adminApi.updateKnowledgeDocument(editingId.value, form.value)
    } else {
      res = await adminApi.createKnowledgeDocument(form.value)
    }
    const saved = res?.data ?? res
    if (saved?.indexStatus === 'FAILED') {
      ElMessage.warning(`文档已保存到数据库，但向量索引同步失败：${saved.indexError || '请检查百炼 API 配置'}`)
    } else {
      ElMessage.success(editingId.value ? '文档已更新并同步索引' : '文档已新增并完成向量化入库')
    }
    showForm.value = false
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e) {
    showApiError(e, '保存文档失败')
  } finally {
    submitting.value = false
  }
}

function openUpload() {
  selectedFile.value = null
  uploadForm.value = { category: 'HOSPITAL_GUIDE', title: '' }
  uploadRef.value?.clearFiles?.()
  showUpload.value = true
}

function handleFileChange(uploadFile: any) {
  selectedFile.value = uploadFile?.raw || null
}

function handleFileRemove() {
  selectedFile.value = null
}

async function submitUpload() {
  if (!selectedFile.value) {
    ElMessage.warning('请先选择要上传的 .md / .txt / .pdf 文件')
    return
  }
  uploading.value = true
  try {
    const res: any = await adminApi.uploadKnowledgeDocument(
      selectedFile.value,
      uploadForm.value.category,
      uploadForm.value.title
    )
    const saved = res?.data ?? res
    if (saved?.indexStatus === 'FAILED') {
      ElMessage.warning(`文件已入库，但向量同步失败：${saved.indexError || '请检查向量服务'}`)
    } else {
      ElMessage.success(`上传成功，已切分为 ${saved?.chunkCount ?? 0} 个向量片段`)
    }
    showUpload.value = false
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e) {
    showApiError(e, '上传知识库文件失败')
  } finally {
    uploading.value = false
  }
}

async function onReindex(row: any) {
  reindexingId.value = row.id
  try {
    const res: any = await adminApi.reindexKnowledgeDocument(row.id)
    const doc = res?.data ?? res
    if (doc?.indexStatus === 'INDEXED') {
      ElMessage.success(`同步成功，共生成 ${doc.chunkCount ?? 0} 个切片`)
    } else {
      ElMessage.error(`同步失败：${doc?.indexError || '请检查配置'}`)
    }
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e) {
    showApiError(e, '同步索引失败')
  } finally {
    reindexingId.value = null
  }
}

async function onToggleStatus(row: any) {
  try {
    await adminApi.toggleKnowledgeDocumentStatus(row.id)
    ElMessage.success(row.status === 1 ? '已停用并从向量库移除' : '已启用并触发向量索引同步')
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e) {
    showApiError(e, '切换状态失败')
  }
}

async function onDelete(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定永久删除「${row.title}」吗？MySQL 原文与 Chroma 对应向量切片将同步删除。`,
      '删除确认',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
    await adminApi.deleteKnowledgeDocument(row.id)
    ElMessage.success('文档已删除')
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close') {
      showApiError(e, '删除文档失败')
    }
  }
}

async function onRebuildAll() {
  try {
    await ElMessageBox.confirm(
      '将清空当前 Chroma 向量集合，并对所有“已启用”的知识文档重新切分与调用阿里云百炼 Embedding API 入库。确认继续吗？',
      '全量重建向量索引',
      { confirmButtonText: '开始重建', cancelButtonText: '取消', type: 'info' }
    )
  } catch {
    return
  }

  rebuilding.value = true
  try {
    const res: any = await adminApi.rebuildKnowledgeIndex()
    const data = res?.data ?? res
    const ok = data?.success_count ?? 0
    const fail = data?.failed_count ?? 0
    const chunks = data?.total_chunks ?? 0
    if (fail > 0) {
      ElMessage.warning(`重建完成：成功 ${ok} 篇，失败 ${fail} 篇，共 ${chunks} 个切片（请将鼠标悬停“索引失败”查看原因）`)
    } else {
      ElMessage.success(`重建完成：共索引 ${ok} 篇文档，生成 ${chunks} 个向量切片`)
    }
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e) {
    showApiError(e, '重建向量索引失败')
  } finally {
    rebuilding.value = false
  }
}

async function onImportSeed() {
  seeding.value = true
  try {
    const res: any = await adminApi.importSeedKnowledgeDocuments(false)
    const data = res?.data ?? res
    const imported = data?.importedCount ?? 0
    if (imported > 0) {
      ElMessage.success(`已补充导入 ${imported} 篇内置种子文档，可点击「全量重建向量索引」完成向量化`)
    } else {
      ElMessage.info('内置 16 篇种子知识文档均已存在，无需重复导入')
    }
    await Promise.all([loadDocuments(), loadStats()])
  } catch (e) {
    showApiError(e, '导入内置种子库失败')
  } finally {
    seeding.value = false
  }
}

function useSampleQuery(q: string) {
  testForm.value.query = q
  runSearchTest()
}

async function runSearchTest() {
  if (!testForm.value.query.trim()) {
    ElMessage.warning('请输入测试检索问题')
    return
  }
  testingSearch.value = true
  testExecuted.value = true
  const start = performance.now()
  try {
    const res: any = await adminApi.searchKnowledgeTest({
      query: testForm.value.query.trim(),
      category: testForm.value.category,
      topK: testForm.value.topK,
      minScore: testForm.value.minScore
    })
    const data = res?.data ?? res
    testHits.value = data?.hits || []
    testLatencyMs.value = Math.round(performance.now() - start)
  } catch (e) {
    testHits.value = []
    testLatencyMs.value = null
    showApiError(e, '向量检索测试失败')
  } finally {
    testingSearch.value = false
  }
}

onMounted(() => {
  loadStats()
  loadDocuments()
})
</script>

<style scoped>
.admin-knowledge-page {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.page-head h2 {
  margin: 0 0 6px;
  font-size: 20px;
  color: var(--sm-text);
}

.page-sub {
  margin: 0;
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.head-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.stat-card {
  background: #fff;
  border: 1px solid var(--sm-border);
  border-radius: 12px;
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.stat-label {
  font-size: 12.5px;
  color: var(--sm-text-secondary);
  font-weight: 500;
}

.stat-value {
  font-size: 26px;
  font-weight: 700;
  color: var(--sm-primary);
  line-height: 1.1;
}

.stat-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  min-height: 28px;
  align-items: center;
}

.stat-meta {
  font-size: 12px;
  color: var(--sm-text-secondary);
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.engine-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 28px;
}

.engine-dot {
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #94a3b8;
  flex-shrink: 0;
}

.engine-dot.ok {
  background: #10b981;
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.2);
}

.engine-dot.warn {
  background: #f59e0b;
  box-shadow: 0 0 0 3px rgba(245, 158, 11, 0.2);
}

.engine-dot.err {
  background: #ef4444;
  box-shadow: 0 0 0 3px rgba(239, 68, 68, 0.2);
}

.engine-text {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
}

.cache-panel {
  background: #fff;
  border: 1px solid var(--sm-border);
  border-radius: 12px;
  padding: 14px 18px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.cache-panel-left {
  display: flex;
  flex-direction: column;
  gap: 10px;
  flex: 1;
  min-width: 280px;
}

.cache-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.cache-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--sm-text);
}

.cache-metrics {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 22px;
  font-size: 12.5px;
  color: var(--sm-text-secondary);
}

.cache-metric-item {
  display: inline-flex;
  align-items: baseline;
  gap: 5px;
}

.metric-val {
  color: var(--sm-primary);
  font-weight: 700;
  font-size: 13.5px;
}

.metric-sub {
  color: var(--sm-text-secondary);
  font-size: 12px;
}

.cache-panel-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.knowledge-tabs {
  background: #fff;
  border: 1px solid var(--sm-border);
  border-radius: 12px;
  padding: 12px 18px 18px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
  align-items: center;
}

.mono-num {
  font-family: var(--sm-font-mono);
  font-weight: 600;
  color: var(--sm-primary);
}

.pagination-wrap {
  margin-top: 16px;
  display: flex;
  justify-content: flex-end;
}

.char-hint {
  margin-top: 4px;
  font-size: 12px;
  color: var(--sm-text-secondary);
}

.search-test-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.test-controls {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
}

.param-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.sample-queries {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.sample-label {
  font-size: 12.5px;
  color: var(--sm-text-secondary);
}

.sample-chip {
  padding: 5px 11px;
  border-radius: 999px;
  border: 1px solid var(--sm-border);
  background: var(--sm-surface-muted);
  color: var(--sm-text-secondary);
  font-size: 12px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.sample-chip:hover {
  border-color: var(--sm-accent);
  color: var(--sm-primary);
  background: rgba(0, 212, 170, 0.08);
}

.test-summary {
  font-size: 13px;
  color: var(--sm-text-secondary);
  display: flex;
  gap: 8px;
}

.hit-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.hit-card {
  border: 1px solid var(--sm-border);
  border-radius: 10px;
  padding: 12px 14px;
  background: #f8fafc;
}

.hit-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.hit-rank {
  font-family: var(--sm-font-mono);
  font-weight: 700;
  color: var(--sm-primary);
}

.hit-title {
  font-weight: 600;
  color: var(--sm-text);
  font-size: 14px;
}

.hit-section {
  font-size: 13px;
  color: var(--sm-text-secondary);
}

.hit-score {
  margin-left: auto;
  font-size: 12px;
  font-weight: 600;
  color: #0f766e;
  background: #ccfbf1;
  padding: 2px 9px;
  border-radius: 999px;
}

.hit-content {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.65;
  color: var(--sm-text);
  background: #fff;
  border: 1px solid var(--sm-border-light);
  border-radius: 8px;
  padding: 10px 12px;
}

@media (max-width: 1200px) {
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 680px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }
}
</style>
