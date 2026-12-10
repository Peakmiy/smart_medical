<template>
<div class="triage-page">
  <div class="triage-header">
    <div class="ai-avatar sm-float">🤖</div>
    <div class="ai-info">
      <h1>AI 智能导诊</h1>
      <p class="session-title">{{ sessionTitle }}</p>
    </div>
    <div class="header-actions">
      <button class="header-btn primary" @click="createNewSession">
        <span>新会话</span>
      </button>
      <button class="header-btn" @click="openSessions">
        <span>历史</span>
      </button>
      <button class="header-btn danger" @click="onClearAllSessions">
        <span>清空</span>
      </button>
    </div>
  </div>

  <div class="msg-area" ref="msgBox">
    <div v-for="(m,i) in messages" :key="i" class="msg-row" :class="m.role">
      <div class="sm-ai-avatar" :class="m.role">
        {{ m.role === 'user' ? '🙂' : '🤖' }}
      </div>
      <!-- 用户消息：纯文本气泡 -->
      <div v-if="m.role==='user'" class="sm-ai-bubble user">
        {{ m.content }}
      </div>
      <!-- AI 消息：结构化卡片 -->
      <div v-else class="sm-ai-bubble assistant triage-card">
        <template v-if="parsed(m.content).hasStructure">
          <div v-if="parsed(m.content).analysis" class="tc-section tc-analysis">
            <div class="tc-label">💬 症状分析</div>
            <div class="tc-text" v-html="parsed(m.content).analysis"></div>
          </div>
          <div v-if="parsed(m.content).department" class="tc-section tc-dept">
            <div class="tc-label">🏥 推荐科室</div>
            <div class="dept-card">
              <span class="dept-name">{{ parsed(m.content).department }}</span>
              <span v-if="parsed(m.content).subDept" class="dept-sub">({{ parsed(m.content).subDept }})</span>
            </div>
          </div>
          <div v-if="parsed(m.content).reason" class="tc-section tc-reason">
            <div class="tc-label">📋 推荐理由</div>
            <div class="tc-text" v-html="parsed(m.content).reason"></div>
          </div>
          <div v-if="parsed(m.content).treatment" class="tc-section tc-treatment">
            <div class="tc-label">💊 治疗建议</div>
            <div class="tc-text" v-html="parsed(m.content).treatment"></div>
          </div>
          <div v-if="parsed(m.content).warning" class="tc-section tc-warning">
            <div class="tc-label">⚠️ 注意事项</div>
            <div class="warning-box" v-html="parsed(m.content).warning"></div>
          </div>
          <div v-if="parsed(m.content).tips" class="tc-section tc-tips">
            <div class="tc-label">🌿 生活调理</div>
            <div class="tc-text" v-html="parsed(m.content).tips"></div>
          </div>
          <div v-if="parsed(m.content).rest" class="tc-section">
            <div class="tc-text" v-html="parsed(m.content).rest"></div>
          </div>
        </template>
        <div v-else class="tc-text" v-html="formatText(m.content)"></div>

        <span v-if="streaming && m===messages[messages.length-1]" class="cursor">|</span>
        <div class="tc-disclaimer">⚠️ 以上为 AI 辅助参考，不替代专业医生诊疗</div>
      </div>
    </div>
  </div>

  <div class="input-bar">
    <van-field
      v-model="input"
      placeholder="请描述您的症状..."
      :disabled="streaming"
      class="triage-input"
      clearable
      @keyup.enter="ask"
    />
    <van-button type="primary" @click="ask" :loading="streaming" class="send-btn">
      咨询
    </van-button>
  </div>

  <!-- 会话列表弹窗 -->
  <van-popup
    v-model:show="sessionsVisible"
    position="bottom"
    round
    :style="{ height: '70%' }"
    class="history-popup"
  >
    <div class="history-header">
      <span class="history-title">导诊会话</span>
      <van-icon name="cross" class="history-close" @click="sessionsVisible = false" />
    </div>
    <div v-if="loadingSessions" class="history-empty">加载中...</div>
    <div v-else-if="!sessionsList.length" class="history-empty">暂无会话，点击右上角"新会话"开始</div>
    <div v-else class="history-list">
      <div
        v-for="s in sessionsList"
        :key="s.id"
        class="history-item"
        :class="{ active: currentSession && currentSession.id === s.id }"
        @click="enterSession(s)"
      >
        <div class="history-time">{{ formatTime(s.updateTime) }} · {{ s.messageCount || 0 }} 条问答</div>
        <div class="history-symptoms">
          <span class="history-label">主题：</span>{{ s.title || '新对话' }}
        </div>
        <button class="session-delete" @click.stop="onDeleteSession(s)">删除</button>
      </div>
    </div>
  </van-popup>
</div>
</template>

<script setup>
import { ref, reactive, nextTick, onMounted } from "vue";
import { showToast, showConfirmDialog } from "vant";
import { API_BASE_URL } from "@/api";
import { patientApi } from "@/api/patient";
import { getAuthByPath } from "@/utils/auth";

const WELCOME = "你好！我是AI导诊助手。请告诉我你的症状或不适，我会帮你分析并推荐合适的就诊科室。";

// 会话状态：每个会话独立保留上下文
const currentSession = ref(null);  // {id, threadId, title, ...}
const messages = ref([]);
const sessionTitle = ref("点击「新会话」开始一次导诊");

// 会话列表
const sessionsVisible = ref(false);
const sessionsList = ref([]);
const loadingSessions = ref(false);

const input = ref("");
const msgBox = ref(null);
const streaming = ref(false);

const _parseCache = reactive({});

function parsed(raw) {
  if (_parseCache[raw]) return _parseCache[raw];
  const r = parseTriage(raw);
  _parseCache[raw] = r;
  return r;
}

function parseTriage(raw) {
  const result = {
    hasStructure: false,
    analysis: "", department: "", subDept: "",
    reason: "", treatment: "", warning: "", tips: "", rest: ""
  };
  if (!raw || !raw.trim()) return result;
  let text = cleanMarkdown(raw);
  text = preprocessInlineMarkers(text);
  const parts = splitBySections(text);
  for (const part of parts) {
    const cls = classifySection(part);
    if (!cls.content.trim()) continue;
    switch (cls.type) {
      case "analysis":
        result.analysis = formatText(cls.content); result.hasStructure = true; break;
      case "department": {
        const { name, sub } = extractDept(cls.content);
        result.department = name; result.subDept = sub; result.hasStructure = true; break;
      }
      case "reason":
        result.reason = formatText(cls.content); result.hasStructure = true; break;
      case "treatment":
        result.treatment = formatText(cls.content); result.hasStructure = true; break;
      case "warning":
        result.warning = formatText(cls.content); result.hasStructure = true; break;
      case "tips":
        result.tips = formatText(cls.content); result.hasStructure = true; break;
      default:
        result.rest += (result.rest ? "<br><br>" : "") + formatText(cls.content);
        if (cls.content.length > 10) result.hasStructure = true;
    }
  }
  return result;
}

function cleanMarkdown(text) {
  return text
    .replace(/\r\n/g, "\n").replace(/\*\*/g, "").replace(/[*_~`]/g, "")
    .replace(/#{1,6}\s*/g, "").replace(/[—–-]\s*#{0,6}\s*/g, "")
    .replace(/^\s*[-*+]\s+/gm, "")
    .replace(/^(重要提醒|免责声明|温馨提示|以上)?[:：]\s*/gm, "")
    .replace(/(?:重要提醒|温馨提示|免责声明|以上)[：:].*$/gm, "")
    .replace(/(?:以上为|⚠️).*替代.*医生.*$/gm, "")
    .replace(/\n{3,}/g, "\n\n").trim();
}

function preprocessInlineMarkers(text) {
  const emojiTags = ["🏥","✅","📋","💊","📝","⚠️","🌿","⭐","❗","🔴","🟡","🟢","💡","📌"];
  const cnLabels = "症状分析|症状组合分析|推荐就诊科室|推荐科室|建议就诊科室|推荐理由|推荐原因|治疗方案|治疗建议|规范治疗|注意事项|重要提醒|禁忌|慎用|生活调理|生活建议|用药须知|日常护理|预防措施|预防建议";
  const sectionRegex = new RegExp(
    `(\\S)\\s*(?:(${emojiTags.join("|")})\\s*)?(${cnLabels})\\s*[:：]?\\s*`, "g");
  text = text.replace(sectionRegex, (m, before, emoji, title) => {
    const prefix = emoji ? `${emoji} ${title}` : title;
    return `${before}\n${prefix}：`;
  });
  text = text.replace(/(\d+[、.．)\s][^\n]*?)\s+(?=\d+[、.．)\s])/g, "$1\n");
  return text.replace(/\n{3,}/g, "\n\n").trim();
}

function splitBySections(text) {
  const sectionKeys = [
    "🏥 症状组合分析","🏥 症状分析","💬 症状分析",
    "✅ 推荐就诊科室","✅ 推荐科室","🏥 推荐科室","建议就诊科室",
    "📋 推荐理由","📋 推荐原因","推荐理由","推荐原因",
    "💊 治疗方案","💊 治疗建议","治疗方案","治疗建议","规范治疗",
    "📝 注意事项","⚠️ 注意事项","⚠️ 重要提醒","注意事项","重要提醒","禁忌","慎用",
    "🌿 生活调理","🌿 生活建议","🌿 用药须知","🌿 日常护理","生活调理","生活建议","用药须知","日常护理","预防措施","预防建议"
  ];
  const escaped = sectionKeys.map(k => k.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"));
  const regex = new RegExp(`(?=(?:^|\n)\\s*(?:${escaped.join("|")})[：:.\\s]*\\n?)`, "g");
  return text.split(regex).map(s => s.trim()).filter(Boolean);
}

function classifySection(text) {
  const lines = text.split("\n");
  const first = lines[0].trim();
  const content = lines.slice(1).join("\n").trim() || first;
  const rules = [
    { type: "analysis",   re: /^(🏥|💬)?\s*症状(组合)?分析|病情分析/ },
    { type: "department", re: /^(✅|🏥)?\s*推荐(就诊)?科室|建议就诊科室/ },
    { type: "reason",     re: /^(📋)?\s*推荐理由|推荐原因/ },
    { type: "treatment",  re: /^(💊)?\s*治疗方案|治疗建议|规范治疗/ },
    { type: "warning",    re: /^(📝|⚠️)?\s*注意事项|重要提醒|禁忌|慎用/ },
    { type: "tips",       re: /^(🌿)?\s*生活调理|生活建议|用药须知|日常护理|预防措施|预防建议/ }
  ];
  for (const rule of rules) {
    if (rule.re.test(first)) return { type: rule.type, content };
  }
  return { type: "rest", content: text };
}

function extractDept(text) {
  const cleaned = text
    .replace(/^(✅|🏥)?\s*推荐(就诊)?科室[:：]?\s*/g, "")
    .replace(/^(📋)?\s*推荐理由[:：]?.*/g, "")
    .replace(/建议就诊科室[:：]?\s*/g, "").trim();
  const primaryMatch = cleaned.match(/首选[:：]?\s*([^（\n,，]+)/);
  const secondaryMatch = cleaned.match(/次选[:：]?\s*([^\n]+)/);
  let name = ""; let sub = "";
  if (primaryMatch) {
    name = primaryMatch[1].trim();
    if (secondaryMatch) sub = "次选：" + secondaryMatch[1].trim();
  } else {
    const firstLine = cleaned.split("\n")[0].trim();
    name = firstLine.length > 30 ? firstLine.slice(0, 30) : firstLine;
  }
  name = name.replace(/[🏥✅📋💊📝⚠️🌿⭐❗🔴🟡🟢💡📌]/g, "").trim();
  return { name, sub };
}

function formatText(text) {
  if (!text) return "";
  let t = escapeHtml(text);
  t = formatLists(t);
  t = t.replace(/\n{2,}/g, "</p><p>").replace(/\n/g, "<br>");
  return wrapTag(t, "p");
}

function formatLists(text) {
  const lines = text.split("\n");
  const out = [];
  let inList = null;
  for (const line of lines) {
    const num = line.match(/^(\d+)[、.．)\s]+(.+)$/);
    const bullet = line.match(/^[-*]\s+(.+)$/);
    if (num) {
      if (inList !== "ol") { if (inList) out.push(`</${inList}>`); out.push("<ol>"); inList = "ol"; }
      out.push(`<li>${num[2].trim()}</li>`);
    } else if (bullet) {
      if (inList !== "ul") { if (inList) out.push(`</${inList}>`); out.push("<ul>"); inList = "ul"; }
      out.push(`<li>${bullet[1].trim()}</li>`);
    } else {
      if (inList) { out.push(`</${inList}>`); inList = null; }
      out.push(line);
    }
  }
  if (inList) out.push(`</${inList}>`);
  return out.join("\n");
}

function escapeHtml(text) {
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
}

function wrapTag(text, tag) {
  const t = text.trim();
  if (!t) return "";
  return `<${tag}>${t}</${tag}>`;
}

function scrollBottom() {
  nextTick(() => {
    if (msgBox.value) msgBox.value.scrollTop = msgBox.value.scrollHeight;
  });
}

// ---------- 会话管理 ----------

/** 进入页面：加载最近一个会话；如果没有则创建新会话 */
onMounted(async () => {
  try {
    const list = await fetchSessions();
    if (list.length > 0) {
      await enterSession(list[0]);
    } else {
      await createNewSession({ silent: true });
    }
  } catch (e) {
    showToast(e.message || "初始化失败");
  }
});

/** 创建新会话（默认会切换到该会话） */
async function createNewSession(opts = {}) {
  try {
    const res = await patientApi.createAiSession();
    // res 可能是 response 对象或 session 直接返回，兼容处理
    const session = res && res.id ? res : (res && res.data ? res.data : null);
    if (!session) throw new Error("创建会话失败");
    if (!opts.silent) showToast("已新建会话");
    currentSession.value = session;
    sessionTitle.value = session.title || "新对话";
    messages.value = [{ role: "assistant", content: WELCOME }];
    // 刷新列表（如果弹窗打开的话）
    if (sessionsVisible.value) await fetchSessions();
  } catch (e) {
    showToast(e.message || "创建会话失败");
  }
}

/** 打开会话列表 */
async function openSessions() {
  sessionsVisible.value = true;
  await fetchSessions();
}

/** 拉取会话列表 */
async function fetchSessions() {
  loadingSessions.value = true;
  try {
    const res = await patientApi.listAiSessions();
    sessionsList.value = unwrapList(res);
    return sessionsList.value;
  } catch (e) {
    showToast(e.message || "加载会话失败");
    return [];
  } finally {
    loadingSessions.value = false;
  }
}

/** 进入某个会话：拉取详情，渲染到聊天区 */
async function enterSession(session) {
  sessionsVisible.value = false;
  if (currentSession.value && currentSession.value.id === session.id) {
    // 已经在该会话里，刷新一下
  }
  try {
    const res = await patientApi.getAiSession(session.id);
    const detail = res && res.session ? res : (res && res.data ? res.data : null);
    if (!detail || !detail.session) {
      showToast("加载会话失败");
      return;
    }
    currentSession.value = detail.session;
    sessionTitle.value = detail.session.title || "新对话";
    // 渲染消息
    const msgs = (detail.messages || []).map(m => ([
      { role: "user", content: m.symptomsInput },
      { role: "assistant", content: m.aiResponse }
    ])).flat().filter(x => x.content);
    messages.value = msgs.length ? msgs : [{ role: "assistant", content: WELCOME }];
    scrollBottom();
  } catch (e) {
    showToast(e.message || "加载会话失败");
  }
}

/** 删除单个会话 */
async function onDeleteSession(session) {
  showConfirmDialog({
    title: "删除会话",
    message: `确定删除「${session.title || '新对话'}」吗？该会话的所有消息也会一并删除。`
  }).then(async () => {
    try {
      await patientApi.deleteAiSession(session.id);
      sessionsList.value = sessionsList.value.filter(s => s.id !== session.id);
      if (currentSession.value && currentSession.value.id === session.id) {
        // 删除当前会话：切换到第一个或新建
        if (sessionsList.value.length) {
          await enterSession(sessionsList.value[0]);
        } else {
          await createNewSession({ silent: true });
        }
      }
      showToast("已删除");
    } catch (e) {
      showToast(e.message || "删除失败");
    }
  }).catch(() => {});
}

/** 清空所有会话 */
async function onClearAllSessions() {
  if (!sessionsList.value.length) {
    showToast("没有可清空的会话");
    return;
  }
  showConfirmDialog({
    title: "清空所有会话",
    message: `确定清空全部 ${sessionsList.value.length} 个会话吗？此操作不可恢复。`
  }).then(async () => {
    try {
      await patientApi.clearAiSessions();
      sessionsList.value = [];
      await createNewSession({ silent: true });
      showToast("已清空");
    } catch (e) {
      showToast(e.message || "清空失败");
    }
  }).catch(() => {});
}

/** 把 axios 返回的多种形态统一成数组 */
function unwrapList(res) {
  if (Array.isArray(res)) return res;
  if (Array.isArray(res?.data)) return res.data;
  if (Array.isArray(res?.data?.data)) return res.data.data;
  return [];
}

function formatTime(t) {
  if (!t) return "";
  const d = new Date(t);
  if (isNaN(d.getTime())) return t;
  const pad = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

// ---------- 发送消息 ----------

async function ask() {
  if (!input.value.trim() || streaming.value) return;
  const q = input.value.trim();

  // 兜底：如果没有当前会话，先建一个
  if (!currentSession.value) {
    await createNewSession({ silent: true });
  }

  const sessionId = currentSession.value.id;
  const threadId = currentSession.value.threadId;

  messages.value.push({ role: "user", content: q });
  messages.value.push({ role: "assistant", content: "" });
  input.value = "";
  scrollBottom();
  streaming.value = true;
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 120000);
  try {
    const { token } = getAuthByPath(location.pathname);
    const resp = await fetch(`${API_BASE_URL}/ai/triage/stream`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'Authorization': `Bearer ${token}` },
      body: JSON.stringify({ symptoms: q, sessionId }),
      signal: controller.signal
    });
    if (!resp.ok) {
      const errText = await resp.text();
      let errMsg = '请求失败';
      try { errMsg = JSON.parse(errText).message || errMsg } catch (e) { /* ignore */ }
      throw new Error(errMsg);
    }
    const reader = resp.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    const aiMsg = messages.value[messages.value.length - 1];
    let completed = false;
    while (!completed) {
      const { value, done } = await reader.read();
      if (done) {
        if (buffer) {
          for (const line of buffer.split('\n')) {
            if (line.startsWith('data:') && line.substring(5).trim()) {
              const d = line.substring(5).trim();
              if (d !== '[COMPLETE]') aiMsg.content += d;
            }
          }
        }
        completed = true;
        break;
      }
      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split('\n');
      buffer = lines.pop() || '';
      for (const line of lines) {
        if (line.startsWith('event:') && line.substring(6).trim() === 'done') continue;
        if (line.startsWith('data:')) {
          const d = line.substring(5).trim();
          if (d === '[COMPLETE]') { completed = true; break; }
          aiMsg.content += d;
          scrollBottom();
        }
      }
    }
    // 发送完成：刷新当前会话标题（如果是首条消息）+ 列表
    if (currentSession.value) {
      currentSession.value.messageCount = (currentSession.value.messageCount || 0) + 1;
      if ((currentSession.value.messageCount || 0) === 1) {
        currentSession.value.title = q.length > 30 ? q.slice(0, 30) + "..." : q;
        sessionTitle.value = currentSession.value.title;
      }
    }
  } catch (e) {
    if (e.name !== 'AbortError') {
      messages.value.pop();
      showToast(e.message || "AI导诊 服务繁忙");
    }
  } finally {
    clearTimeout(timeout);
    streaming.value = false;
  }
}
</script>

<style scoped>
.triage-page{
  position: fixed;
  top: var(--van-nav-bar-height, 46px);
  bottom: var(--van-tabbar-height, 50px);
  left: 0; right: 0;
  width: 100%;
  background: var(--sm-bg, #f5f6fa);
  z-index: 1;
  display:flex; flex-direction:column;
}

.triage-header {
  background: linear-gradient(135deg, #0a4f5c 0%, #1490a1 100%);
  color: #fff;
  padding: 14px 16px;
  display: flex; align-items: center; gap: 12px;
  position: relative; z-index: 2; flex-shrink: 0;
}

.ai-avatar {
  width: 44px; height: 44px; border-radius: 50%;
  background: rgba(255,255,255,0.18);
  display: flex; align-items: center; justify-content: center;
  font-size: 24px;
  border: 2px solid rgba(255,255,255,0.3);
  flex-shrink: 0;
}
.ai-info { flex: 1; min-width: 0; overflow:hidden; }
.ai-info h1 { color:#fff; font-size:17px; font-weight:600; margin:0; }
.session-title {
  color:rgba(255,255,255,0.85); font-size:12px; margin:2px 0 0;
  white-space:nowrap; overflow:hidden; text-overflow:ellipsis;
}

.header-actions { display:flex; align-items:center; gap:6px; flex-shrink:0; }
.header-btn {
  background:rgba(255,255,255,0.14); border:none; border-radius:6px;
  color:#fff; font-size:12px; padding:5px 9px; cursor:pointer;
  display:flex; align-items:center; line-height:1; white-space:nowrap;
}
.header-btn:active { background:rgba(255,255,255,0.28); }
.header-btn.primary { background:rgba(0,212,170,0.25); }
.header-btn.primary:active { background:rgba(0,212,170,0.4); }
.header-btn.danger { background:rgba(239,68,68,0.22); }
.header-btn.danger:active { background:rgba(239,68,68,0.38); }

.msg-area{ flex:1; min-height:0; overflow-y:auto; padding:16px; padding-bottom:12px; }

.msg-row { display:flex; gap:10px; margin-bottom:16px; align-items:flex-start; }
.msg-row.user { flex-direction:row-reverse; }

.sm-ai-avatar {
  width:32px; height:32px; border-radius:50%;
  display:flex; align-items:center; justify-content:center;
  font-size:16px; flex-shrink:0; background:#e8ecf1;
}
.sm-ai-avatar.user { background:var(--sm-primary,#0a4f5c); }

.cursor{ animation:blink 1s step-end infinite; margin-left:2px; color:var(--sm-primary); }
@keyframes blink{0%,100%{opacity:1} 50%{opacity:0}}

.input-bar{
  display:flex; align-items:center;
  padding:10px 12px; background:#fff;
  border-top:1px solid #eef0f4;
  gap:10px;
  padding-bottom:calc(10px + env(safe-area-inset-bottom,0px));
  box-shadow:0 -2px 12px rgba(10,79,92,0.06);
  flex-shrink:0;
}
.triage-input{ flex:1; background:#f5f6fa; border-radius:22px; overflow:hidden; }
.triage-input :deep(.van-field__control){ padding:8px 6px; }
.send-btn{ height:40px; border-radius:20px !important; padding:0 18px; font-weight:500; flex-shrink:0; }

.sm-ai-bubble.user {
  max-width:78%; padding:10px 14px;
  border-radius:16px 4px 16px 16px;
  background:var(--sm-primary,#0a4f5c); color:#fff;
  font-size:14px; line-height:1.55;
  word-break:break-word;
}

.sm-ai-bubble.assistant.triage-card {
  max-width:92%; min-width:0;
  background:#fff; border-radius:14px;
  box-shadow:0 1px 8px rgba(10,79,92,0.08), 0 0 0 1px rgba(10,79,92,0.04);
  padding:4px 0; overflow:hidden;
}

.tc-section { padding:10px 14px; }
.tc-section + .tc-section { border-top:1px dashed #eef0f4; }

.tc-label {
  font-size:12px; font-weight:600; color:#0a4f5c;
  margin-bottom:4px; letter-spacing:0.3px;
  display:flex; align-items:center; gap:4px;
}

.tc-text {
  font-size:13.5px; color:#374151; line-height:1.55;
  word-break:break-word;
}
.tc-text :deep(p) { margin:0 0 3px; }
.tc-text :deep(p:last-child) { margin-bottom:0; }

.tc-text :deep(ol), .tc-text :deep(ul) { margin:4px 0 4px 18px; padding:0; }
.tc-text :deep(li) { margin-bottom:3px; line-height:1.55; }
.tc-text :deep(li)::marker { color:#0a4f5c; font-weight:600; }

.dept-card {
  display:inline-flex; align-items:center; gap:6px; flex-wrap:wrap;
  background:linear-gradient(135deg,#ecfdf5 0%,#d1fae5 100%);
  border:1px solid #a7f3d0; border-radius:10px; padding:10px 14px;
}
.dept-name { font-size:17px; font-weight:700; color:#065f46; letter-spacing:0.5px; }
.dept-sub { font-size:13px; color:#047857; font-weight:500; }

.warning-box {
  background:linear-gradient(135deg,#fefce8 0%,#fef3c7 100%);
  border:1px solid #fcd34d; border-left:3px solid #f59e0b;
  border-radius:8px; padding:10px 12px;
  font-size:13px; color:#92400e; line-height:1.55;
  word-break:break-word;
}
.warning-box :deep(ol), .warning-box :deep(ul) { margin:4px 0 4px 18px; padding:0; }
.warning-box :deep(li) { margin-bottom:3px; }

.tc-disclaimer {
  margin:6px 14px 10px;
  padding:6px 10px;
  background:#fafafa; border-radius:8px;
  font-size:11px; color:#9ca3af;
  text-align:center; letter-spacing:0.3px;
}

/* ---- 会话列表弹窗 ---- */
.history-popup .van-popup__content { display:flex; flex-direction:column; height:100%; }
.history-header {
  display:flex; align-items:center; justify-content:space-between;
  padding:14px 16px; border-bottom:1px solid #eef0f4; flex-shrink:0;
}
.history-title { font-size:16px; font-weight:600; color:#1f2937; }
.history-close { font-size:20px; color:#9ca3af; padding:4px; }

.history-list { flex:1; overflow-y:auto; padding:12px 16px; }
.history-empty {
  flex:1; display:flex; align-items:center; justify-content:center;
  color:#9ca3af; font-size:14px;
}
.history-item {
  background:#f9fafb; border-radius:10px; padding:12px;
  margin-bottom:10px; cursor:pointer;
  border:1px solid #eef0f4;
  position:relative;
}
.history-item.active {
  background:#ecfeff; border-color:#67e8f9;
}
.history-item:active { background:#f3f4f6; }
.history-time { font-size:12px; color:#6b7280; margin-bottom:6px; }
.history-symptoms {
  font-size:13px; color:#374151; line-height:1.55;
  display:-webkit-box; -webkit-line-clamp:2; -webkit-box-orient:vertical;
  overflow:hidden; margin-bottom:4px;
  padding-right:60px;
}
.history-label { color:#0a4f5c; font-weight:500; }
.session-delete {
  position:absolute; right:10px; bottom:10px;
  background:transparent; border:1px solid #fca5a5; color:#dc2626;
  border-radius:6px; font-size:11px; padding:3px 8px;
}
.session-delete:active { background:#fee2e2; }
</style>