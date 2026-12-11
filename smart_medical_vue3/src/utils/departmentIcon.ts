export interface DeptIconMeta {
  key: DeptIconKey
  bg: string
  color: string
  hoverShadow: string
}

export type DeptIconKey =
  | 'respiratory'
  | 'digestive'
  | 'cardiology'
  | 'neurology'
  | 'endocrinology'
  | 'nephrology'
  | 'general-surgery'
  | 'orthopedics'
  | 'urology'
  | 'pediatrics'
  | 'obgyn'
  | 'ophthalmology'
  | 'ent'
  | 'dental'
  | 'dermatology'
  | 'psychiatry'
  | 'tcm'
  | 'general-practice'
  | 'default'

const ICON_META_MAP: Record<DeptIconKey, DeptIconMeta> = {
  respiratory: {
    key: 'respiratory',
    bg: '#E6F7FA',
    color: '#0891B2',
    hoverShadow: 'rgba(8, 145, 178, 0.28)'
  },
  digestive: {
    key: 'digestive',
    bg: '#FEF3C7',
    color: '#D97706',
    hoverShadow: 'rgba(217, 119, 6, 0.26)'
  },
  cardiology: {
    key: 'cardiology',
    bg: '#FFF1F2',
    color: '#E11D48',
    hoverShadow: 'rgba(225, 29, 72, 0.26)'
  },
  neurology: {
    key: 'neurology',
    bg: '#F3E8FF',
    color: '#7C3AED',
    hoverShadow: 'rgba(124, 58, 237, 0.26)'
  },
  endocrinology: {
    key: 'endocrinology',
    bg: '#EEF2FF',
    color: '#4F46E5',
    hoverShadow: 'rgba(79, 70, 229, 0.26)'
  },
  nephrology: {
    key: 'nephrology',
    bg: '#E0F2FE',
    color: '#0284C7',
    hoverShadow: 'rgba(2, 132, 199, 0.26)'
  },
  'general-surgery': {
    key: 'general-surgery',
    bg: '#E6F4F1',
    color: '#0A4F5C',
    hoverShadow: 'rgba(10, 79, 92, 0.28)'
  },
  orthopedics: {
    key: 'orthopedics',
    bg: '#F1F5F9',
    color: '#334155',
    hoverShadow: 'rgba(51, 65, 85, 0.25)'
  },
  urology: {
    key: 'urology',
    bg: '#E6F0FF',
    color: '#1D4ED8',
    hoverShadow: 'rgba(29, 78, 216, 0.26)'
  },
  pediatrics: {
    key: 'pediatrics',
    bg: '#FFF7ED',
    color: '#EA580C',
    hoverShadow: 'rgba(234, 88, 12, 0.26)'
  },
  obgyn: {
    key: 'obgyn',
    bg: '#FDF2F8',
    color: '#DB2777',
    hoverShadow: 'rgba(219, 39, 119, 0.26)'
  },
  ophthalmology: {
    key: 'ophthalmology',
    bg: '#EFF6FF',
    color: '#2563EB',
    hoverShadow: 'rgba(37, 99, 235, 0.26)'
  },
  ent: {
    key: 'ent',
    bg: '#FFFBEB',
    color: '#B45309',
    hoverShadow: 'rgba(180, 83, 9, 0.25)'
  },
  dental: {
    key: 'dental',
    bg: '#ECFEFF',
    color: '#0E7490',
    hoverShadow: 'rgba(14, 116, 144, 0.26)'
  },
  dermatology: {
    key: 'dermatology',
    bg: '#FFF1EC',
    color: '#DC533E',
    hoverShadow: 'rgba(220, 83, 62, 0.25)'
  },
  psychiatry: {
    key: 'psychiatry',
    bg: '#EDE9FE',
    color: '#6D28D9',
    hoverShadow: 'rgba(109, 40, 217, 0.26)'
  },
  tcm: {
    key: 'tcm',
    bg: '#ECFDF5',
    color: '#059669',
    hoverShadow: 'rgba(5, 150, 105, 0.26)'
  },
  'general-practice': {
    key: 'general-practice',
    bg: '#E8FAF5',
    color: '#0D9488',
    hoverShadow: 'rgba(13, 148, 136, 0.26)'
  },
  default: {
    key: 'default',
    bg: '#E8F7FA',
    color: '#0A4F5C',
    hoverShadow: 'rgba(10, 79, 92, 0.26)'
  }
}

const EXACT_NAME_MAP: Record<string, DeptIconKey> = {
  呼吸内科: 'respiratory',
  消化内科: 'digestive',
  心血管内科: 'cardiology',
  神经内科: 'neurology',
  内分泌科: 'endocrinology',
  肾内科: 'nephrology',
  普通外科: 'general-surgery',
  骨科: 'orthopedics',
  泌尿外科: 'urology',
  儿科: 'pediatrics',
  妇产科: 'obgyn',
  眼科: 'ophthalmology',
  耳鼻咽喉科: 'ent',
  口腔科: 'dental',
  皮肤科: 'dermatology',
  精神心理科: 'psychiatry',
  中医科: 'tcm',
  全科医学科: 'general-practice'
}

const KEYWORD_RULES: Array<{ keywords: string[]; key: DeptIconKey }> = [
  { keywords: ['呼吸', '肺', '胸内', '哮喘'], key: 'respiratory' },
  { keywords: ['消化', '胃', '肠', '肝胆'], key: 'digestive' },
  { keywords: ['心血', '心内', '心脏', '心外', '血管'], key: 'cardiology' },
  { keywords: ['神经', '脑'], key: 'neurology' },
  { keywords: ['内分泌', '代谢', '糖尿', '甲状'], key: 'endocrinology' },
  { keywords: ['肾'], key: 'nephrology' },
  { keywords: ['泌尿', '男科'], key: 'urology' },
  { keywords: ['骨', '脊柱', '关节', '创伤', '运动医学'], key: 'orthopedics' },
  { keywords: ['外科', '普外', '甲乳', '肛肠', '手术'], key: 'general-surgery' },
  { keywords: ['儿', '新生儿', '小儿'], key: 'pediatrics' },
  { keywords: ['妇', '产', '生殖', '乳腺'], key: 'obgyn' },
  { keywords: ['眼', '视光', '屈光'], key: 'ophthalmology' },
  { keywords: ['耳', '鼻', '咽', '喉', '头颈'], key: 'ent' },
  { keywords: ['口腔', '牙', '颌面'], key: 'dental' },
  { keywords: ['皮肤', '美容', '整形', '烧伤'], key: 'dermatology' },
  { keywords: ['精神', '心理', '睡眠', '情感'], key: 'psychiatry' },
  { keywords: ['中医', '针灸', '推拿', '中西医', '理疗', '康复'], key: 'tcm' },
  { keywords: ['全科', '体检', '健康管理', '保健', '综合'], key: 'general-practice' }
]

export function getDepartmentIconMeta(name?: string | null): DeptIconMeta {
  const normalized = String(name || '').trim()
  if (!normalized) return ICON_META_MAP.default

  const exactKey = EXACT_NAME_MAP[normalized]
  if (exactKey) return ICON_META_MAP[exactKey]

  for (const rule of KEYWORD_RULES) {
    if (rule.keywords.some((kw) => normalized.includes(kw))) {
      return ICON_META_MAP[rule.key]
    }
  }

  return ICON_META_MAP.default
}
