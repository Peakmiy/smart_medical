<template>
  <div class="triage-workspace sm-fade-in">
    <!-- 左侧常驻会话列表（桌面端） -->
    <aside class="session-sidebar sm-surface-card">
      <div class="sidebar-top">
        <div class="sidebar-title">
          <el-icon><ChatLineSquare /></el-icon>
          <span>导诊会话</span>
        </div>
        <el-button type="primary" size="small" :icon="Plus" @click="createNewSession()">
          新会话
        </el-button>
      </div>

      <div class="sidebar-list">
        <div v-if="loadingSessions" class="sidebar-placeholder">
          <el-skeleton :rows="4" animated />
        </div>
        <el-empty
          v-else-if="!sessionsList.length"
          description="暂无历史会话"
          :image-size="64"
        />
        <div v-else class="session-items">
          <div
            v-for="s in sessionsList"
            :key="s.id"
            class="session-item"
            :class="{ active: currentSession && currentSession.id === s.id }"
            @click="enterSession(s)"
          >
            <div class="session-item-main">
              <div class="session-item-title">{{ s.title || '新对话' }}</div>
              <div class="session-item-meta">
                <span>{{ formatTime(s.updateTime) || '刚刚' }}</span>
                <span class="meta-dot">·</span>
                <span>{{ s.messageCount || 0 }} 轮</span>
              </div>
            </div>
            <el-button
              class="session-del-btn"
              text
              circle
              size="small"
              type="danger"
              title="删除会话"
              @click.stop="onDeleteSession(s)"
            >
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>
      </div>

      <div class="sidebar-footer">
        <el-button
          class="clear-all-btn"
          text
          type="danger"
          :disabled="!sessionsList.length"
          @click="onClearAllSessions"
        >
          <el-icon><Delete /></el-icon>
          <span>清空全部会话</span>
        </el-button>
      </div>
    </aside>

    <!-- 右侧主对话区 -->
    <section class="chat-panel sm-surface-card">
      <header class="chat-header">
        <div class="chat-header-left">
          <div class="ai-badge-avatar">
            <svg
              width="24"
              height="24"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="M12 4.5V7" />
              <circle cx="12" cy="3.5" r="1" />
              <rect x="4" y="7" width="16" height="12" rx="4" />
              <path d="M2 12v2" />
              <path d="M22 12v2" />
              <circle cx="9.2" cy="12.4" r="1" fill="currentColor" stroke="none" />
              <circle cx="14.8" cy="12.4" r="1" fill="currentColor" stroke="none" />
              <path d="M9.5 15.8h5" />
            </svg>
          </div>
          <div class="chat-header-info">
            <div class="chat-title-row">
              <h1>AI 智能导诊助手</h1>
              <span class="status-chip" :class="{ busy: streaming }">
                <span class="status-dot"></span>
                {{ streaming ? (streamStatus || '正在分析症状...') : '在线待命' }}
              </span>
            </div>
            <p class="chat-session-sub">{{ sessionTitle }}</p>
          </div>
        </div>

        <div class="chat-header-actions">
          <el-button class="mobile-history-btn" plain size="small" @click="mobileHistoryVisible = true">
            <el-icon><Clock /></el-icon>
            <span>历史会话</span>
          </el-button>
          <el-button plain size="small" :icon="Plus" @click="createNewSession()">
            新建导诊
          </el-button>
          <el-button type="primary" plain size="small" @click="router.push('/patient/departments')">
            科室挂号
          </el-button>
        </div>
      </header>

      <!-- 消息滚动区 -->
      <div class="msg-scroll" ref="msgBox">
        <div class="msg-inner">
          <div v-for="(m, i) in renderedMessages" :key="i" class="msg-row" :class="m.role">
            <UserAvatar
              v-if="m.role === 'user'"
              :src="store.avatar"
              text="我"
              :size="36"
              class="msg-avatar user"
            />
            <div v-else class="msg-avatar assistant">
              <svg
                width="20"
                height="20"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="1.8"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="M12 4.5V7" />
                <circle cx="12" cy="3.5" r="1" />
                <rect x="4" y="7" width="16" height="12" rx="4" />
                <path d="M2 12v2" />
                <path d="M22 12v2" />
                <circle cx="9.2" cy="12.4" r="1" fill="currentColor" stroke="none" />
                <circle cx="14.8" cy="12.4" r="1" fill="currentColor" stroke="none" />
                <path d="M9.5 15.8h5" />
              </svg>
            </div>

            <div v-if="m.role === 'user'" class="bubble-user">
              {{ m.content }}
            </div>

            <div v-else class="bubble-ai">
              <div v-if="m.cacheMeta?.cached" class="cache-hit-badge">
                <span class="cache-hit-dot" aria-hidden="true"></span>
                <span>院内常见问题 · 极速回复</span>
              </div>
              <template v-if="m.parsed.hasStructure">
                <div v-if="m.parsed.analysis" class="tc-section">
                  <div class="tc-label">症状分析</div>
                  <div class="tc-text" v-html="m.parsed.analysis"></div>
                </div>

                <div
                  v-if="m.parsed.departmentItems.length || m.parsed.departmentRaw"
                  class="tc-section"
                >
                  <div class="tc-label">推荐就诊科室</div>
                  <div
                    v-if="m.parsed.departmentRaw"
                    class="tc-text dept-raw-note"
                    v-html="m.parsed.departmentRaw"
                  ></div>
                  <div v-if="m.parsed.departmentItems.length" class="dept-recommend-list">
                    <div
                      v-for="(item, idx) in m.parsed.departmentItems"
                      :key="idx"
                      class="dept-recommend-bar"
                      :class="item.role"
                    >
                      <div class="dept-info-main">
                        <div class="dept-info-head">
                          <span class="dept-role-badge" :class="item.role">{{ item.label }}</span>
                          <span v-if="item.rawName" class="dept-name">{{ item.rawName }}</span>
                          <span
                            v-if="item.rawName && !item.matchedDept"
                            class="dept-ext-tag"
                          >
                            院外参考专科
                          </span>
                        </div>
                        <p v-if="item.note" class="dept-note">{{ item.note }}</p>
                      </div>
                      <el-button
                        v-if="item.matchedDept"
                        type="primary"
                        :plain="item.role !== 'primary'"
                        size="small"
                        @click="goToDept(item.matchedDept)"
                      >
                        {{ item.role === 'primary' ? '前往挂号' : '去该科挂号' }}
                        <el-icon class="el-icon--right"><ArrowRight /></el-icon>
                      </el-button>
                    </div>
                  </div>
                </div>

                <div v-if="m.parsed.reason" class="tc-section">
                  <div class="tc-label">推荐理由</div>
                  <div class="tc-text" v-html="m.parsed.reason"></div>
                </div>

                <div v-if="m.parsed.treatment" class="tc-section">
                  <div class="tc-label">治疗建议</div>
                  <div class="tc-text" v-html="m.parsed.treatment"></div>
                </div>

                <div v-if="m.parsed.warning" class="tc-section">
                  <div class="tc-label is-warning">
                    <el-icon><Warning /></el-icon>
                    <span>注意事项</span>
                  </div>
                  <div class="warning-box" v-html="m.parsed.warning"></div>
                </div>

                <div v-if="m.parsed.tips" class="tc-section">
                  <div class="tc-label">生活调理</div>
                  <div class="tc-text" v-html="m.parsed.tips"></div>
                </div>

                <div v-if="m.parsed.rest" class="tc-section">
                  <div class="tc-text" v-html="m.parsed.rest"></div>
                </div>
              </template>
              <div
                v-else-if="streaming && i === renderedMessages.length - 1 && !m.plainHtml"
                class="tc-section tc-thinking"
              >
                <span class="thinking-dots" aria-hidden="true">
                  <span></span><span></span><span></span>
                </span>
                <span>{{ streamStatus || '正在分析您的症状，请稍候...' }}</span>
              </div>
              <div v-else class="tc-section">
                <div class="tc-text" v-html="m.plainHtml"></div>
              </div>

              <div
                v-if="streaming && i === renderedMessages.length - 1 && streamStatus && (m.parsed.hasStructure || m.plainHtml)"
                class="tc-section tc-thinking tc-tool-status"
              >
                <span class="thinking-dots" aria-hidden="true">
                  <span></span><span></span><span></span>
                </span>
                <span>{{ streamStatus }}</span>
              </div>

              <span
                v-if="streaming && i === renderedMessages.length - 1 && (m.parsed.hasStructure || m.plainHtml)"
                class="cursor"
              >▍</span>

              <!-- RAG 院内知识库参考依据（可折叠） -->
              <div v-if="m.sources && m.sources.length" class="rag-sources-box">
                <button
                  type="button"
                  class="rag-sources-toggle"
                  @click="toggleSourcesExpanded(i)"
                >
                  <span class="rag-sources-head">
                    <el-icon class="rag-sources-icon"><Reading /></el-icon>
                    <span>参考依据（命中 {{ m.sources.length }} 条院内医学知识）</span>
                  </span>
                  <el-icon class="rag-chevron" :class="{ open: isSourcesExpanded(i) }">
                    <ArrowRight />
                  </el-icon>
                </button>
                <div v-if="isSourcesExpanded(i)" class="rag-sources-list">
                  <div
                    v-for="(src, sIdx) in m.sources"
                    :key="sIdx"
                    class="rag-source-item"
                  >
                    <div class="rag-source-meta">
                      <span class="rag-cat-tag" :class="sourceCategoryClass(src.category)">
                        {{ src.categoryLabel || sourceCategoryLabel(src.category) }}
                      </span>
                      <span class="rag-source-title">{{ src.title }}</span>
                      <span v-if="src.section && src.section !== src.title" class="rag-source-section">
                        · {{ src.section }}
                      </span>
                      <span v-if="typeof src.score === 'number'" class="rag-score-pill">
                        匹配度 {{ Math.round(src.score * 100) }}%
                      </span>
                    </div>
                    <p v-if="src.snippet" class="rag-source-snippet">{{ src.snippet }}</p>
                  </div>
                </div>
              </div>

              <div v-if="m.parsed.hasStructure" class="tc-disclaimer">
                <el-icon class="tc-disclaimer-icon"><InfoFilled /></el-icon>
                <span>以上内容由 AI 辅助生成，仅供参考，不替代执业医师面对面诊疗</span>
              </div>
            </div>
          </div>

          <!-- 初始空白对话快捷症状提问 -->
          <div v-if="messages.length <= 1 && !streaming" class="quick-prompts">
            <div class="quick-prompts-title">常见症状快速描述（点击直接提问）</div>
            <div class="quick-prompts-grid">
              <button
                v-for="(prompt, idx) in quickPrompts"
                :key="idx"
                type="button"
                class="prompt-chip"
                @click="useQuickPrompt(prompt)"
              >
                <span>{{ prompt }}</span>
                <el-icon><ArrowRight /></el-icon>
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- 底部输入区 -->
      <footer class="composer-bar">
        <div class="composer-inner">
          <el-input
            v-model="input"
            type="textarea"
            :autosize="{ minRows: 1, maxRows: 4 }"
            resize="none"
            :disabled="streaming"
            placeholder="请详细描述您的不适部位、持续时间、伴随症状（Enter 发送，Shift + Enter 换行）..."
            class="composer-input"
            @keydown.enter.exact.prevent="ask"
          />
          <el-button
            type="primary"
            class="composer-send"
            :loading="streaming"
            :disabled="!input.trim() && !streaming"
            @click="ask"
          >
            <el-icon v-if="!streaming"><Promotion /></el-icon>
            <span>{{ streaming ? '分析中' : '发送咨询' }}</span>
          </el-button>
        </div>
      </footer>
    </section>

    <!-- 窄屏历史会话抽屉 -->
    <el-drawer v-model="mobileHistoryVisible" title="导诊历史会话" direction="ltr" size="300px" append-to-body>
      <div class="drawer-session-wrap">
        <el-button type="primary" style="width: 100%; margin-bottom: 14px" :icon="Plus" @click="createNewSession(); mobileHistoryVisible = false">
          新建导诊会话
        </el-button>
        <div v-if="sessionsList.length" class="session-items">
          <div
            v-for="s in sessionsList"
            :key="s.id"
            class="session-item"
            :class="{ active: currentSession && currentSession.id === s.id }"
            @click="enterSession(s); mobileHistoryVisible = false"
          >
            <div class="session-item-main">
              <div class="session-item-title">{{ s.title || '新对话' }}</div>
              <div class="session-item-meta">
                <span>{{ formatTime(s.updateTime) || '刚刚' }}</span>
                <span class="meta-dot">·</span>
                <span>{{ s.messageCount || 0 }} 轮</span>
              </div>
            </div>
            <el-button
              class="session-del-btn"
              text
              circle
              size="small"
              type="danger"
              @click.stop="onDeleteSession(s)"
            >
              <el-icon><Delete /></el-icon>
            </el-button>
          </div>
        </div>
        <el-empty v-else description="暂无历史会话" :image-size="60" />
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Delete, ChatLineSquare, ArrowRight, Promotion, Clock, Warning, InfoFilled, Reading } from '@element-plus/icons-vue'
import { API_BASE_URL } from '@/api'
import { patientApi } from '@/api/patient'
import { getAuthByPath, clearAuthByPath } from '@/utils/auth'
import { useUserStore } from '@/stores/user'
import UserAvatar from '@/components/UserAvatar.vue'
import {
  parseTriage,
  renderMarkdown,
  decodeSseDataLine,
  type HospitalDept,
  type ParsedTriage
} from '@/utils/triageParser'

interface AiSession {
  id: number
  title?: string
  messageCount?: number
  updateTime?: string
}

interface RagSource {
  docId?: number | null
  title: string
  category?: string
  categoryLabel?: string
  section?: string
  score?: number
  snippet?: string
}

interface CacheHitMeta {
  cached: boolean
  cacheLayer?: string
  similarity?: number
  category?: string
}

interface ChatMessage {
  role: 'user' | 'assistant'
  content: string
  sources?: RagSource[]
  cacheMeta?: CacheHitMeta
}

interface AiHistoryItem {
  symptomsInput?: string
  aiResponse?: string
  sourcesJson?: string
}

const router = useRouter()
const store = useUserStore()

const WELCOME = '你好！我是 AI 智能导诊助手。请告诉我你的不适症状、想咨询的药品注意事项，或本院挂号、检查前准备及号源问题，我会结合本院医学知识库为你解答。'

const quickPrompts = [
  '持续干咳两天，伴随轻微低烧和喉咙痛，应该挂什么科？',
  '最近一周饭后经常胃胀、反酸，偶尔上腹部隐痛',
  '吃甲硝唑期间能喝酒吗？有哪些用药安全禁忌？',
  '做无痛胃镜和抽血检查前需要空腹多久？需要注意什么？',
  '挂号后超时未支付会怎样？已支付的预约可以退号退款吗？',
  '上下楼梯时右膝关节酸痛，久坐起身时有轻微弹响'
]

const expandedSources = ref<Record<number, boolean>>({})

function toggleSourcesExpanded(idx: number) {
  expandedSources.value = {
    ...expandedSources.value,
    [idx]: !expandedSources.value[idx]
  }
}

function isSourcesExpanded(idx: number) {
  return Boolean(expandedSources.value[idx])
}

function parseSourcesJson(raw?: string | null): RagSource[] {
  if (!raw || !raw.trim()) return []
  try {
    const parsed = JSON.parse(raw)
    if (Array.isArray(parsed)) return parsed
    if (parsed && Array.isArray(parsed.sources)) return parsed.sources
  } catch {
    // 兼容异常或历史空数据
  }
  return []
}

function sourceCategoryLabel(cat?: string) {
  if (cat === 'TRIAGE_GUIDE') return '临床分诊指南'
  if (cat === 'DRUG_MANUAL') return '院内药品说明书'
  if (cat === 'HOSPITAL_GUIDE') return '本院就医指南'
  return '院内医学知识'
}

function sourceCategoryClass(cat?: string) {
  if (cat === 'TRIAGE_GUIDE') return 'cat-triage'
  if (cat === 'DRUG_MANUAL') return 'cat-drug'
  if (cat === 'HOSPITAL_GUIDE') return 'cat-hospital'
  return ''
}

const currentSession = ref<AiSession | null>(null)
const messages = ref<ChatMessage[]>([])
let activeAbortController: AbortController | null = null
let abortedByTimeout = false

function abortActiveStream() {
  if (activeAbortController) {
    abortedByTimeout = false
    activeAbortController.abort()
    activeAbortController = null
  }
  streamStatus.value = ''
}

onBeforeUnmount(() => {
  abortActiveStream()
})
const sessionTitle = ref('点击左侧「新会话」开始一次导诊')

const sessionsList = ref<AiSession[]>([])
const loadingSessions = ref(false)
const mobileHistoryVisible = ref(false)

const departments = ref<HospitalDept[]>([])
const input = ref('')
const msgBox = ref<HTMLElement | null>(null)
const streaming = ref(false)
const streamStatus = ref('')

const EMPTY_PARSED: ParsedTriage = {
  hasStructure: false,
  analysis: '',
  departmentItems: [],
  departmentRaw: '',
  reason: '',
  treatment: '',
  warning: '',
  tips: '',
  rest: ''
}

const renderedMessages = computed(() => {
  const list = messages.value
  const depts = departments.value
  const isBusy = streaming.value
  return list.map((m, idx) => {
    if (m.role !== 'assistant') {
      return { ...m, parsed: EMPTY_PARSED, plainHtml: '' }
    }
    const isLastStreaming = isBusy && idx === list.length - 1
    const isPendingInitialHeading =
      isLastStreaming && /^\s*#{1,6}\s*[^\n]{0,16}$/.test(m.content || '')
    const p = parseTriage(m.content, depts, isLastStreaming)
    return {
      ...m,
      parsed: p,
      plainHtml: p.hasStructure || isPendingInitialHeading ? '' : renderMarkdown(m.content)
    }
  })
})

function scrollBottom() {
  nextTick(() => {
    if (msgBox.value) msgBox.value.scrollTop = msgBox.value.scrollHeight
  })
}

function goToDept(dept: HospitalDept | null) {
  if (dept && dept.id != null) {
    router.push('/patient/doctors/' + dept.id)
    return
  }
  router.push('/patient/departments')
}

function useQuickPrompt(prompt: string) {
  input.value = prompt
  ask()
}

// ---------- 会话管理 ----------

function isAuthError(e: any) {
  const status = e?.response?.status
  return Boolean(e?.isAuthError || status === 401 || status === 403)
}

onMounted(async () => {
  patientApi.getDepartments().then(res => {
    departments.value = unwrapList<HospitalDept>(res)
  }).catch(() => {})

  try {
    const list = await fetchSessions()
    if (list === null) return
    if (list.length > 0) {
      await enterSession(list[0])
    } else {
      await createNewSession({ silent: true })
    }
  } catch (e: any) {
    if (!isAuthError(e)) {
      ElMessage.error(e?.message || '初始化失败')
    }
  }
})

async function createNewSession(opts: { silent?: boolean } = {}) {
  abortActiveStream()
  try {
    const res: any = await patientApi.createAiSession()
    const session: AiSession | null = res && res.id ? res : (res && res.data ? res.data : null)
    if (!session) throw new Error('创建会话失败')
    if (!opts.silent) ElMessage.success('已新建导诊会话')
    currentSession.value = session
    sessionTitle.value = session.title || '新对话'
    expandedSources.value = {}
    messages.value = [{ role: 'assistant', content: WELCOME }]
    await fetchSessions()
  } catch (e: any) {
    if (!isAuthError(e)) {
      ElMessage.error(e?.message || '创建会话失败')
    }
  }
}

async function fetchSessions() {
  loadingSessions.value = true
  try {
    const res = await patientApi.listAiSessions()
    sessionsList.value = unwrapList<AiSession>(res)
    return sessionsList.value
  } catch (e: any) {
    if (!isAuthError(e)) {
      ElMessage.error(e?.message || '加载会话列表失败')
    }
    return null
  } finally {
    loadingSessions.value = false
  }
}

async function enterSession(session: AiSession) {
  abortActiveStream()
  try {
    const res: any = await patientApi.getAiSession(session.id)
    const detail = res && res.session ? res : (res && res.data ? res.data : null)
    if (!detail || !detail.session) {
      ElMessage.error('加载会话失败')
      return
    }
    currentSession.value = detail.session
    sessionTitle.value = detail.session.title || '新对话'
    expandedSources.value = {}
    const msgs: ChatMessage[] = ((detail.messages || []) as AiHistoryItem[])
      .flatMap((m): ChatMessage[] => [
        { role: 'user', content: m.symptomsInput || '' },
        { role: 'assistant', content: m.aiResponse || '', sources: parseSourcesJson(m.sourcesJson) }
      ])
      .filter(x => x.content)
    messages.value = msgs.length ? msgs : [{ role: 'assistant', content: WELCOME }]
    scrollBottom()
  } catch (e: any) {
    if (!isAuthError(e)) {
      ElMessage.error(e?.message || '加载会话失败')
    }
  }
}

async function onDeleteSession(session: AiSession) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${session.title || '新对话'}」吗？该会话的所有消息将一并删除。`,
      '删除会话',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
    if (currentSession.value && currentSession.value.id === session.id) {
      abortActiveStream()
    }
    await patientApi.deleteAiSession(session.id)
    sessionsList.value = sessionsList.value.filter(s => s.id !== session.id)
    if (currentSession.value && currentSession.value.id === session.id) {
      if (sessionsList.value.length) {
        await enterSession(sessionsList.value[0])
      } else {
        await createNewSession({ silent: true })
      }
    }
    ElMessage.success('会话已删除')
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close' && !isAuthError(e)) {
      ElMessage.error(e?.message || '删除失败')
    }
  }
}

async function onClearAllSessions() {
  if (!sessionsList.value.length) {
    ElMessage.info('没有可清空的会话')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确定清空全部 ${sessionsList.value.length} 个会话吗？此操作不可恢复。`,
      '清空所有会话',
      { confirmButtonText: '确认清空', cancelButtonText: '取消', type: 'warning' }
    )
    abortActiveStream()
    await patientApi.clearAiSessions()
    sessionsList.value = []
    await createNewSession({ silent: true })
    ElMessage.success('已清空全部会话')
  } catch (e: any) {
    if (e !== 'cancel' && e !== 'close' && !isAuthError(e)) {
      ElMessage.error(e?.message || '清空失败')
    }
  }
}

function unwrapList<T = any>(res: any): T[] {
  if (Array.isArray(res)) return res
  if (Array.isArray(res?.data)) return res.data
  if (Array.isArray(res?.data?.data)) return res.data.data
  return []
}

function formatTime(t?: string) {
  if (!t) return ''
  const d = new Date(t)
  if (isNaN(d.getTime())) return t
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

// ---------- 发送消息 ----------

async function ask() {
  if (!input.value.trim() || streaming.value) return
  const q = input.value.trim()

  if (!currentSession.value) {
    await createNewSession({ silent: true })
  }
  if (!currentSession.value) {
    return
  }

  const sessionId = currentSession.value.id

  messages.value.push({ role: 'user', content: q })
  messages.value.push({ role: 'assistant', content: '' })
  input.value = ''
  scrollBottom()
  streaming.value = true
  streamStatus.value = ''

  abortActiveStream()
  const controller = new AbortController()
  activeAbortController = controller
  abortedByTimeout = false
  const timeout = setTimeout(() => {
    abortedByTimeout = true
    controller.abort()
  }, 120000)

  try {
    const { token } = getAuthByPath(location.pathname)
    const resp = await fetch(`${API_BASE_URL}/ai/triage/stream`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Authorization': `Bearer ${token}` },
      body: JSON.stringify({ symptoms: q, sessionId }),
      signal: controller.signal
    })
    if (!resp.ok) {
      const errText = await resp.text()
      let errMsg = '请求失败'
      try { errMsg = JSON.parse(errText).message || errMsg } catch { /* ignore */ }
      if (resp.status === 401) {
        clearAuthByPath(location.pathname)
        ElMessage.warning(errMsg !== '请求失败' ? errMsg : '登录已过期，请重新登录')
        router.push('/patient/login')
        messages.value.pop()
        return
      }
      if (resp.status === 403) {
        ElMessage.error(errMsg !== '请求失败' ? errMsg : '无权限访问导诊服务')
        messages.value.pop()
        return
      }
      throw new Error(errMsg)
    }

    if (!resp.body) {
      throw new Error('响应流不可用')
    }

    const reader = resp.body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''
    const aiMsg = messages.value[messages.value.length - 1]
    let completed = false
    let currentEvent = ''
    let streamError = ''

    const handleSseLine = (rawLine: string) => {
      const line = rawLine.replace(/\r$/, '')
      if (!line) {
        currentEvent = ''
        return
      }
      if (line.startsWith('event:')) {
        currentEvent = line.substring(6).trim()
        return
      }
      if (line.startsWith('data:')) {
        const rawData = line.startsWith('data: ') ? line.substring(6) : line.substring(5)
        if (currentEvent === 'status') {
          try {
            const parsed = JSON.parse(rawData)
            streamStatus.value = parsed.status || ''
          } catch {
            streamStatus.value = rawData.trim()
          }
          scrollBottom()
          return
        }
        if (currentEvent === 'sources') {
          const parsedSources = parseSourcesJson(rawData)
          if (parsedSources.length) {
            aiMsg.sources = parsedSources
            scrollBottom()
          }
          return
        }
        if (currentEvent === 'meta') {
          try {
            const parsedMeta = JSON.parse(rawData)
            if (parsedMeta && parsedMeta.cached) {
              aiMsg.cacheMeta = parsedMeta
            }
          } catch {
            // 忽略异常元信息帧
          }
          return
        }
        if (currentEvent === 'error') {
          try {
            const parsed = JSON.parse(rawData)
            streamError = parsed.error || rawData
          } catch {
            streamError = rawData || 'AI 导诊服务繁忙，请稍后再试'
          }
          completed = true
          return
        }
        const { done: isDone, delta } = decodeSseDataLine(line)
        if (isDone) { completed = true; return }
        if (delta) {
          if (streamStatus.value) streamStatus.value = ''
          aiMsg.content += delta
          scrollBottom()
        }
      }
    }

    while (!completed) {
      const { value, done } = await reader.read()
      if (done) {
        if (buffer) {
          for (const rawLine of buffer.split('\n')) {
            handleSseLine(rawLine)
            if (completed) break
          }
        }
        completed = true
        break
      }
      buffer += decoder.decode(value, { stream: true })
      const lines = buffer.split('\n')
      buffer = lines.pop() || ''
      for (const rawLine of lines) {
        handleSseLine(rawLine)
        if (completed) break
      }
    }

    if (streamError) {
      throw new Error(streamError)
    }

    if (currentSession.value && currentSession.value.id === sessionId && aiMsg.content) {
      currentSession.value.messageCount = (currentSession.value.messageCount || 0) + 1
      if ((currentSession.value.messageCount || 0) === 1) {
        currentSession.value.title = q.length > 30 ? q.slice(0, 30) + '...' : q
        sessionTitle.value = currentSession.value.title
      }
      const inList = sessionsList.value.find(s => s.id === sessionId)
      if (inList) {
        inList.title = currentSession.value.title
        inList.messageCount = currentSession.value.messageCount
        inList.updateTime = new Date().toISOString()
      }
    }
  } catch (e: any) {
    if (e?.name === 'AbortError') {
      if (abortedByTimeout) {
        messages.value.pop()
        ElMessage.error('AI 导诊响应超时，请稍后再试')
      }
    } else {
      messages.value.pop()
      ElMessage.error(e?.message || 'AI 导诊服务繁忙，请稍后再试')
    }
  } finally {
    clearTimeout(timeout)
    if (activeAbortController === controller) {
      activeAbortController = null
    }
    streamStatus.value = ''
    streaming.value = false
  }
}
</script>

<style scoped>
.triage-workspace {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 300px 1fr;
  gap: 18px;
}

/* ---------- Sidebar ---------- */
.session-sidebar {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.sidebar-top {
  padding: 18px 16px 14px;
  border-bottom: 1px solid var(--sm-border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.sidebar-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 15px;
  font-weight: 700;
  color: var(--sm-text);
}

.sidebar-list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 12px;
}

.sidebar-placeholder {
  padding: 8px;
}

.session-items {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.session-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 12px;
  border-radius: 12px;
  border: 1px solid transparent;
  background: var(--sm-surface-muted);
  cursor: pointer;
  transition: all 0.2s ease;
}

.session-item:hover {
  background: #F0F9FA;
  border-color: rgba(10, 79, 92, 0.16);
}

.session-item.active {
  background: linear-gradient(135deg, rgba(10, 79, 92, 0.08) 0%, rgba(0, 212, 170, 0.12) 100%);
  border-color: rgba(0, 212, 170, 0.5);
}

.session-item-main {
  flex: 1;
  min-width: 0;
}

.session-item-title {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--sm-text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  margin-bottom: 4px;
}

.session-item-meta {
  font-size: 11.5px;
  color: var(--sm-text-muted);
  display: flex;
  align-items: center;
  gap: 4px;
}

.session-del-btn {
  opacity: 0;
  color: var(--sm-text-muted) !important;
  transition: opacity 0.18s ease, color 0.18s ease, background-color 0.18s ease;
}

.session-del-btn:hover {
  color: var(--sm-danger) !important;
  background-color: #FEF2F2 !important;
}

.session-item:hover .session-del-btn,
.session-item.active .session-del-btn {
  opacity: 1;
}

.sidebar-footer {
  padding: 10px 12px;
  border-top: 1px solid var(--sm-border-light);
  display: flex;
  justify-content: center;
}

.clear-all-btn {
  width: 100%;
  height: 36px;
  border-radius: 10px !important;
  font-size: 13px;
  color: var(--sm-text-secondary) !important;
  transition: all 0.2s ease;
}

.clear-all-btn:not(.is-disabled):hover {
  color: var(--sm-danger) !important;
  background-color: #FEF2F2 !important;
}

/* ---------- Chat Panel ---------- */
.chat-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}

.chat-header {
  padding: 16px 24px;
  border-bottom: 1px solid var(--sm-border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  background: linear-gradient(90deg, #F8FCFD 0%, #FFFFFF 100%);
  flex-shrink: 0;
}

.chat-header-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.ai-badge-avatar {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: 0 4px 12px rgba(10, 79, 92, 0.2);
}

.chat-header-info {
  min-width: 0;
}

.chat-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.chat-title-row h1 {
  font-size: 17px;
  font-weight: 700;
}

.status-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 11.5px;
  font-weight: 500;
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--sm-accent-soft);
  color: var(--sm-primary);
}

.status-chip .status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--sm-success);
}

.status-chip.busy .status-dot {
  background: var(--sm-warning);
  animation: blink 1s infinite;
}

.chat-session-sub {
  font-size: 12.5px;
  color: var(--sm-text-muted);
  margin-top: 2px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.chat-header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.mobile-history-btn {
  display: none;
}

/* ---------- Messages ---------- */
.msg-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 24px 28px;
  background: var(--sm-surface-muted);
}

.msg-inner {
  max-width: 860px;
  margin: 0 auto;
}

.msg-row {
  display: flex;
  gap: 12px;
  margin-bottom: 20px;
  align-items: flex-start;
}

.msg-row.user {
  flex-direction: row-reverse;
}

.msg-avatar {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 600;
  flex-shrink: 0;
}

.msg-avatar.assistant {
  background: var(--sm-accent-soft);
  color: var(--sm-primary);
  border: 1px solid rgba(0, 212, 170, 0.3);
}

.msg-avatar.user {
  background: linear-gradient(135deg, var(--sm-primary), var(--sm-primary-light));
  color: #fff;
}

.bubble-user {
  max-width: 72%;
  padding: 12px 18px;
  border-radius: 16px 4px 16px 16px;
  background: linear-gradient(135deg, var(--sm-primary) 0%, var(--sm-primary-light) 100%);
  color: #fff;
  font-size: 14.5px;
  line-height: 1.65;
  word-break: break-word;
  box-shadow: 0 4px 14px rgba(10, 79, 92, 0.16);
}

.bubble-ai {
  max-width: 86%;
  min-width: 0;
  background: #fff;
  border-radius: 4px 16px 16px 16px;
  border: 1px solid var(--sm-border);
  box-shadow: var(--sm-shadow-xs);
  overflow: hidden;
}

.tc-section {
  padding: 14px 18px;
}

.tc-section + .tc-section {
  border-top: 1px dashed var(--sm-border);
}

.tc-label {
  font-size: 13px;
  font-weight: 700;
  color: var(--sm-primary);
  margin-bottom: 6px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.tc-label.is-warning {
  color: #B45309;
}

.tc-text {
  font-size: 14px;
  color: var(--sm-text-secondary);
  line-height: 1.7;
  word-break: break-word;
}

.tc-text :deep(p) {
  margin: 0 0 6px;
}

.tc-text :deep(p:last-child) {
  margin-bottom: 0;
}

.tc-text :deep(ol),
.tc-text :deep(ul),
.warning-box :deep(ol),
.warning-box :deep(ul) {
  margin: 6px 0 6px 20px;
  padding: 0;
}

.tc-text :deep(li),
.warning-box :deep(li) {
  margin-bottom: 4px;
}

.tc-text :deep(li:last-child),
.warning-box :deep(li:last-child) {
  margin-bottom: 0;
}

.tc-text :deep(strong) {
  color: var(--sm-text);
  font-weight: 600;
}

.tc-text :deep(h4) {
  margin: 8px 0 4px;
  font-size: 14px;
  font-weight: 700;
  color: var(--sm-primary);
}

.tc-text :deep(.md-table-wrap) {
  margin: 8px 0;
  overflow-x: auto;
  border: 1px solid var(--sm-border);
  border-radius: 10px;
}

.tc-text :deep(.md-table-wrap table) {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  line-height: 1.55;
  background: #fff;
}

.tc-text :deep(.md-table-wrap th),
.tc-text :deep(.md-table-wrap td) {
  padding: 8px 12px;
  text-align: left;
  border-bottom: 1px solid var(--sm-border-light);
  vertical-align: top;
}

.tc-text :deep(.md-table-wrap th) {
  background: var(--sm-surface-muted);
  color: var(--sm-text);
  font-weight: 600;
  white-space: nowrap;
}

.tc-text :deep(.md-table-wrap tbody tr:last-child td) {
  border-bottom: none;
}

.tc-text :deep(.md-table-wrap tbody tr:nth-child(even)) {
  background: #FAFCFC;
}

.warning-box :deep(p) {
  margin: 0 0 6px;
}

.warning-box :deep(p:last-child) {
  margin-bottom: 0;
}

.warning-box :deep(strong) {
  color: #78350F;
  font-weight: 700;
}

.dept-raw-note {
  margin-bottom: 10px;
}

.dept-recommend-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.dept-recommend-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border-radius: 12px;
  background: linear-gradient(135deg, #ECFDF5 0%, #E6FAF5 100%);
  border: 1px solid #A7F3D0;
}

.dept-recommend-bar.secondary {
  padding: 10px 14px;
  background: #F8FAFC;
  border: 1px solid var(--sm-border);
}

.dept-info-main {
  flex: 1;
  min-width: 0;
}

.dept-info-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.dept-role-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  flex-shrink: 0;
}

.dept-role-badge.primary {
  background: #059669;
  color: #fff;
}

.dept-role-badge.secondary {
  background: #E2E8F0;
  color: #475569;
}

.dept-name {
  font-size: 17px;
  font-weight: 700;
  color: #065F46;
}

.dept-recommend-bar.secondary .dept-name {
  font-size: 15px;
  color: var(--sm-text);
}

.dept-ext-tag {
  font-size: 11.5px;
  color: #64748B;
  background: #F1F5F9;
  border: 1px solid #E2E8F0;
  padding: 1px 7px;
  border-radius: 6px;
}

.dept-note {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--sm-text-secondary);
  line-height: 1.5;
}

.warning-box {
  background: linear-gradient(135deg, #FEFCE8 0%, #FEF3C7 100%);
  border: 1px solid #FCD34D;
  border-left: 4px solid #F59E0B;
  border-radius: 10px;
  padding: 12px 14px;
  font-size: 13.5px;
  color: #92400E;
  line-height: 1.65;
}

.tc-disclaimer {
  margin: 0 18px 14px;
  padding: 8px 12px;
  background: #F8FAFC;
  border-radius: 8px;
  font-size: 11.5px;
  color: var(--sm-text-muted);
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}

.tc-disclaimer-icon {
  font-size: 13px;
  color: var(--sm-slate-light);
  flex-shrink: 0;
}

.tc-thinking {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  font-size: 13.5px;
  color: var(--sm-text-muted);
}

.tc-tool-status {
  padding-top: 8px;
  padding-bottom: 10px;
  font-size: 12.5px;
  color: var(--sm-primary);
}

.thinking-dots {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.thinking-dots span {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--sm-primary);
  opacity: 0.35;
  animation: thinkingPulse 1.2s infinite ease-in-out;
}

.thinking-dots span:nth-child(2) {
  animation-delay: 0.2s;
}

.thinking-dots span:nth-child(3) {
  animation-delay: 0.4s;
}

@keyframes thinkingPulse {
  0%, 80%, 100% { opacity: 0.3; transform: scale(0.85); }
  40% { opacity: 1; transform: scale(1.1); }
}

.cursor {
  display: inline-block;
  margin-left: 18px;
  margin-bottom: 8px;
  color: var(--sm-primary);
  animation: blink 1s step-end infinite;
}

@keyframes blink {
  0%, 100% { opacity: 1; }
  50% { opacity: 0; }
}

/* ---------- Quick prompts ---------- */
.quick-prompts {
  margin-top: 24px;
  padding: 20px 22px;
  border-radius: var(--sm-radius-lg);
  background: #fff;
  border: 1px solid var(--sm-border);
}

.quick-prompts-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--sm-text-secondary);
  margin-bottom: 12px;
}

.quick-prompts-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}

.prompt-chip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  text-align: left;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--sm-border);
  background: var(--sm-surface-muted);
  color: var(--sm-text-secondary);
  font-size: 13px;
  line-height: 1.45;
  cursor: pointer;
  transition: all 0.2s ease;
}

.prompt-chip:hover {
  border-color: var(--sm-accent);
  background: var(--sm-sky);
  color: var(--sm-primary);
}

/* ---------- Cache Hit Badge ---------- */
.cache-hit-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin: 12px 18px 0;
  padding: 3px 10px;
  border-radius: 999px;
  background: linear-gradient(90deg, rgba(16, 185, 129, 0.12), rgba(14, 165, 233, 0.1));
  border: 1px solid rgba(16, 185, 129, 0.28);
  color: #0f766e;
  font-size: 11.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.cache-hit-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #10b981;
  box-shadow: 0 0 0 2px rgba(16, 185, 129, 0.22);
}

/* ---------- RAG Sources ---------- */
.rag-sources-box {
  margin-top: 12px;
  border: 1px solid rgba(10, 79, 92, 0.14);
  border-radius: 10px;
  background: rgba(240, 249, 250, 0.65);
  overflow: hidden;
}

.rag-sources-toggle {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  border: none;
  background: transparent;
  color: var(--sm-primary);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background 0.15s ease;
}

.rag-sources-toggle:hover {
  background: rgba(0, 212, 170, 0.08);
}

.rag-sources-head {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.rag-sources-icon {
  font-size: 14px;
  color: var(--sm-accent);
}

.rag-chevron {
  font-size: 12px;
  transition: transform 0.2s ease;
}

.rag-chevron.open {
  transform: rotate(90deg);
}

.rag-sources-list {
  padding: 6px 12px 10px;
  border-top: 1px dashed rgba(10, 79, 92, 0.12);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.rag-source-item {
  padding: 8px 10px;
  border-radius: 8px;
  background: #fff;
  border: 1px solid var(--sm-border-light);
}

.rag-source-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 4px;
  font-size: 12px;
}

.rag-cat-tag {
  display: inline-block;
  padding: 1px 7px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  background: #e6f4f1;
  color: #0a4f5c;
}

.rag-cat-tag.cat-drug {
  background: #fef3c7;
  color: #92400e;
}

.rag-cat-tag.cat-triage {
  background: #fee2e2;
  color: #991b1b;
}

.rag-cat-tag.cat-hospital {
  background: #e0f2fe;
  color: #075985;
}

.rag-source-title {
  font-weight: 600;
  color: var(--sm-text);
}

.rag-source-section {
  color: var(--sm-text-secondary);
}

.rag-score-pill {
  margin-left: auto;
  font-size: 11px;
  font-weight: 600;
  color: #0f766e;
  background: #ccfbf1;
  padding: 1px 7px;
  border-radius: 999px;
}

.rag-source-snippet {
  margin: 0;
  font-size: 12px;
  line-height: 1.55;
  color: var(--sm-text-secondary);
}

/* ---------- Composer ---------- */
.composer-bar {
  padding: 14px 24px 16px;
  background: #fff;
  border-top: 1px solid var(--sm-border-light);
  flex-shrink: 0;
}

.composer-inner {
  max-width: 860px;
  margin: 0 auto;
  display: flex;
  align-items: flex-end;
  gap: 12px;
}

.composer-input {
  flex: 1;
}

.composer-input :deep(.el-textarea__inner) {
  padding: 11px 14px;
  font-size: 14px;
  background: var(--sm-surface-muted);
  border-radius: 12px !important;
  box-shadow: 0 0 0 1px var(--sm-border) inset;
}

.composer-input :deep(.el-textarea__inner:focus) {
  background: #fff;
  box-shadow: 0 0 0 1px var(--sm-primary) inset, 0 0 0 3px rgba(10, 79, 92, 0.08);
}

.composer-send {
  height: 44px;
  padding: 0 22px;
  font-weight: 600;
  flex-shrink: 0;
}

/* ---------- Responsive ---------- */
@media (max-width: 960px) {
  .triage-workspace {
    grid-template-columns: 1fr;
  }
  .session-sidebar {
    display: none;
  }
  .mobile-history-btn {
    display: inline-flex;
  }
  .quick-prompts-grid {
    grid-template-columns: 1fr;
  }
  .msg-scroll {
    padding: 16px;
  }
  .composer-bar {
    padding: 12px 14px;
  }
}
</style>
