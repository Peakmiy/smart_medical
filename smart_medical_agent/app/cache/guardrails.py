"""导诊问答缓存的文本归一化、医疗安全护栏与药品实体一致性校验。"""

from __future__ import annotations

import hashlib
import re
from dataclasses import dataclass

# 标点与空白清理
_PUNCT_RE = re.compile(r"[\s,，。\.！!？\?、;；:：\"'“”‘’（）()【】\[\]《》<>~～…·—\-_/\\|]+")
_LEADING_FILLER_RE = re.compile(
    r"^(?:你好啊?|您好啊?|哈喽|嗨|小医|请问一下|请问|麻烦问一下|麻烦问下|想问一下|我想问一下|想咨询一下|我想咨询一下|帮我查一下|帮我看看|请教一下|咨询一下)+"
)
_TRAILING_FILLER_RE = re.compile(
    r"(?:谢谢啊?|感谢啊?|谢谢你|麻烦了|请问|呀|啊|呢|吧|嘛|吗|么|哦|哈)+$"
)

# 1. 红旗危急症状词（命中任意一条即强制透传 LLM，绝不走缓存）
_RED_FLAG_RE = re.compile(
    r"(?:胸痛|胸闷痛|心前区痛|压榨性|大汗淋漓|出冷汗|向左肩|向左臂|放射痛|"
    r"呼吸困难|喘不上气|喘不过气|窒息|口唇发紫|紫绀|"
    r"口角歪斜|口眼歪斜|吐字不清|言语不清|一侧肢体无力|偏瘫|肢体麻木无力|"
    r"意识模糊|意识障碍|昏迷|晕厥|抽搐|惊厥|"
    r"大出血|呕血|吐血|咯血|黑便|柏油样便|"
    r"剧烈头痛|雷击样头痛|突发视力丧失|剧烈腹痛|板状腹|"
    r"高热不退|高烧不退|40度|41度|39\.[5-9]|40\.\d|41\.\d|"
    r"自杀|自残|轻生|割腕|中毒|误服|休克|喉头水肿)"
)

# 2. 特殊人群与明确年龄/孕周（命中即跳过缓存，避免成人/儿童/孕妇误复用）
_SPECIAL_POPULATION_RE = re.compile(
    r"(?:孕妇|怀孕|孕期|孕早|孕中|孕晚|妊娠|备孕|哺乳|喂奶|月子|产后|"
    r"新生儿|婴儿|幼儿|宝宝|儿童|小孩|小朋友|孩子|未成年|"
    r"老人|老年人|高龄|透析|肾衰|肾功能不全|肝衰|肝功能不全|"
    r"化疗|放疗|肿瘤|癌症|术前|术后|"
    r"\d+\s*(?:岁|周岁|个月|月龄|孕周|周孕)|"
    r"[一二三四五六七八九十两]+\s*(?:岁|周岁|个月|月龄|孕周))"
)

# 3. 实时号源 / 医生专长 / 个人预约隐私 / 相对日期词（命中即跳过缓存）
_REALTIME_OR_PRIVATE_RE = re.compile(
    r"(?:今天|明天|后天|大后天|本周|这周|下周|下个月|\d{4}-\d{1,2}-\d{1,2}|\d{1,2}月\d{1,2}[日号]|"
    r"号源|余号|有没有号|还有号|还有名额|排班|出诊|停诊|"
    r"哪位医生|哪个医生|推荐.{0,4}医生|擅长.{0,6}医生|找.{0,4}医生|医生专长|医生简介|"
    r"预约记录|我的预约|我的挂号|查我的|帮我查.{0,6}(?:预约|挂号)|查一下.{0,6}(?:预约|挂号)|"
    r"查.{1,4}的预约|我的就诊|我挂的|我预约的|我之前挂|我是[\u4e00-\u9fa5]{2,4}|"
    r"[\u4e00-\u9fa5]{1,3}(?:医生|医师|主任|大夫)(?:的|在|明天|今天|出诊|挂号|排班|擅长|怎么))"
)

# 4. 本院 40 种常用药品 + 临床高频药名（含商品名/别名 -> 规范名映射）
_DRUG_ALIASES: dict[str, str] = {
    # 抗感染 / 解热镇痛 / 抗过敏
    "阿莫西林": "阿莫西林",
    "布洛芬": "布洛芬",
    "芬必得": "布洛芬",
    "美林": "布洛芬",
    "奥美拉唑": "奥美拉唑",
    "洛赛克": "奥美拉唑",
    "雷贝拉唑": "雷贝拉唑",
    "泮托拉唑": "泮托拉唑",
    "艾司奥美拉唑": "艾司奥美拉唑",
    "蒙脱石散": "蒙脱石散",
    "蒙脱石": "蒙脱石散",
    "思密达": "蒙脱石散",
    "硝酸咪康唑": "硝酸咪康唑",
    "咪康唑": "硝酸咪康唑",
    "达克宁": "硝酸咪康唑",
    "氯雷他定": "氯雷他定",
    "开瑞坦": "氯雷他定",
    "西替利嗪": "西替利嗪",
    "藿香正气水": "藿香正气水",
    "藿香正气": "藿香正气水",
    "板蓝根": "板蓝根",
    "复方甘草片": "复方甘草片",
    "甘草片": "复方甘草片",
    "维生素c": "维生素C",
    "维c": "维生素C",
    # 心血管与代谢内分泌
    "苯磺酸氨氯地平": "氨氯地平",
    "氨氯地平": "氨氯地平",
    "络活喜": "氨氯地平",
    "硝苯地平": "硝苯地平",
    "阿托伐他汀": "阿托伐他汀",
    "立普妥": "阿托伐他汀",
    "瑞舒伐他汀": "瑞舒伐他汀",
    "酒石酸美托洛尔": "美托洛尔",
    "美托洛尔": "美托洛尔",
    "倍他乐克": "美托洛尔",
    "阿司匹林": "阿司匹林",
    "拜阿司匹林": "阿司匹林",
    "氯吡格雷": "氯吡格雷",
    "华法林": "华法林",
    "二甲双胍": "二甲双胍",
    "格华止": "二甲双胍",
    "左甲状腺素钠": "左甲状腺素钠",
    "左甲状腺素": "左甲状腺素钠",
    "优甲乐": "左甲状腺素钠",
    "胰岛素": "胰岛素",
    # 呼吸与消化
    "孟鲁司特钠": "孟鲁司特钠",
    "孟鲁司特": "孟鲁司特钠",
    "顺尔宁": "孟鲁司特钠",
    "氨溴索": "氨溴索",
    "沐舒坦": "氨溴索",
    "布地奈德": "布地奈德",
    "莫沙必利": "莫沙必利",
    "多潘立酮": "多潘立酮",
    "吗丁啉": "多潘立酮",
    "铝碳酸镁": "铝碳酸镁",
    "达喜": "铝碳酸镁",
    "双歧杆菌三联活菌": "双歧杆菌三联活菌",
    "双歧杆菌": "双歧杆菌三联活菌",
    "培菲康": "双歧杆菌三联活菌",
    # 眼耳鼻咽喉与口腔
    "左氧氟沙星": "左氧氟沙星",
    "莫西沙星": "莫西沙星",
    "环丙沙星": "环丙沙星",
    "诺氟沙星": "诺氟沙星",
    "玻璃酸钠": "玻璃酸钠",
    "糠酸莫米松": "糠酸莫米松",
    "莫米松": "糠酸莫米松",
    "内舒拿": "糠酸莫米松",
    "艾洛松": "糠酸莫米松",
    "桉柠蒎": "桉柠蒎",
    "切诺": "桉柠蒎",
    "甲硝唑": "甲硝唑",
    "替硝唑": "替硝唑",
    "奥硝唑": "奥硝唑",
    "复方氯己定": "复方氯己定",
    "氯己定": "复方氯己定",
    # 皮肤 / 骨科 / 泌尿
    "莫匹罗星": "莫匹罗星",
    "百多邦": "莫匹罗星",
    "塞来昔布": "塞来昔布",
    "西乐葆": "塞来昔布",
    "氟比洛芬": "氟比洛芬",
    "泽普思": "氟比洛芬",
    "坦索罗辛": "坦索罗辛",
    "哈乐": "坦索罗辛",
    # 儿科 / 神经 / 心理 / 中医
    "对乙酰氨基酚": "对乙酰氨基酚",
    "扑热息痛": "对乙酰氨基酚",
    "泰诺林": "对乙酰氨基酚",
    "甲钴胺": "甲钴胺",
    "弥可保": "甲钴胺",
    "氟桂利嗪": "氟桂利嗪",
    "西比灵": "氟桂利嗪",
    "右佐匹克隆": "右佐匹克隆",
    "艾司西酞普兰": "艾司西酞普兰",
    "来士普": "艾司西酞普兰",
    "补中益气丸": "补中益气丸",
    "逍遥丸": "逍遥丸",
    # 常见泛称抗生素/中成药（防范“头孢喝酒 vs 头孢喝牛奶”等高危误命中）
    "头孢克肟": "头孢克肟",
    "头孢克洛": "头孢克洛",
    "头孢呋辛": "头孢呋辛",
    "头孢拉定": "头孢拉定",
    "头孢地尼": "头孢地尼",
    "头孢": "头孢",
    "青霉素": "青霉素",
    "阿奇霉素": "阿奇霉素",
    "罗红霉素": "罗红霉素",
    "克拉霉素": "克拉霉素",
    "红霉素": "红霉素",
    "连花清瘟": "连花清瘟",
    "感冒灵": "感冒灵",
}

# 按关键词长度倒序匹配，优先命中更具体的药名（如先命中“头孢克肟”再兜底“头孢”）
_SORTED_DRUG_KEYS = sorted(_DRUG_ALIASES.keys(), key=len, reverse=True)

# 药品安全动作 / 禁忌维度分组（用于 L2 语义匹配防跨维度误命中）
_DRUG_ACTION_PATTERNS: list[tuple[str, re.Pattern[str]]] = [
    ("ALCOHOL", re.compile(r"(?:喝酒|饮酒|酒精|啤酒|白酒|红酒|黄酒|酒类|双硫仑|藿香正气)")),
    ("DAIRY_BEVERAGE", re.compile(r"(?:牛奶|豆浆|酸奶|喝奶|喝茶|浓茶|咖啡|柚子|西柚|葡萄柚|果汁)")),
    ("TIMING_EMPTY", re.compile(r"(?:空腹|饭前|餐前)")),
    ("TIMING_AFTER_MEAL", re.compile(r"(?:饭后|餐后|随餐)")),
    ("TIMING_BEDTIME", re.compile(r"(?:睡前|晚上吃|临睡)")),
    ("STOP_DRUG", re.compile(r"(?:停药|停几天|造影|检查前|呼气试验|胃镜前)")),
    ("ALLERGY", re.compile(r"(?:过敏|皮疹|交叉过敏)")),
    ("INTERACTION", re.compile(r"(?:一起吃|同服|合用|联合用药|配伍|冲突|相互作用|能不能和)")),
    ("SIDE_EFFECT", re.compile(r"(?:副作用|不良反应|危害|伤胃|伤肝|伤肾|禁忌)")),
    ("DOSAGE", re.compile(r"(?:怎么吃|吃几片|吃几粒|一次吃|一天几次|用法|用量|嚼碎|掰开|吞服)")),
]


@dataclass(frozen=True)
class GuardrailDecision:
    cacheable: bool
    normalized_query: str
    query_hash: str
    allow_semantic: bool
    bypass_reason: str | None = None
    drug_entities: tuple[str, ...] = ()
    drug_actions: tuple[str, ...] = ()


def normalize_query(text: str | None) -> str:
    """对用户输入做去空白、去标点、大小写归一化与首尾礼貌语气词裁剪。"""
    if not text or not isinstance(text, str):
        return ""
    cleaned = _PUNCT_RE.sub("", text.strip().lower())
    if not cleaned:
        return ""
    stripped = _LEADING_FILLER_RE.sub("", cleaned)
    stripped = _TRAILING_FILLER_RE.sub("", stripped)
    return stripped or cleaned


def hash_normalized_query(normalized: str) -> str:
    return hashlib.sha256(normalized.encode("utf-8")).hexdigest()[:32]


def extract_drug_signature(text: str | None) -> tuple[tuple[str, ...], tuple[str, ...]]:
    """提取提问中涉及的规范药品实体与用药动作/禁忌维度。"""
    if not text or not isinstance(text, str):
        return (), ()
    lowered = text.lower()

    found_drugs: list[str] = []
    # 避免“头孢克肟”同时重复命中泛称“头孢”
    remaining = lowered
    for alias in _SORTED_DRUG_KEYS:
        if alias in remaining:
            canonical = _DRUG_ALIASES[alias]
            if canonical not in found_drugs:
                found_drugs.append(canonical)
            remaining = remaining.replace(alias, " ")

    found_actions: list[str] = []
    for action_code, pattern in _DRUG_ACTION_PATTERNS:
        if pattern.search(lowered):
            found_actions.append(action_code)

    return tuple(sorted(found_drugs)), tuple(sorted(found_actions))


def evaluate_cache_eligibility(prompt: str | None) -> GuardrailDecision:
    """对首轮提问执行医疗安全护栏校验，决定是否允许查/写缓存及是否允许 L2 语义匹配。"""
    raw = (prompt or "").strip()
    normalized = normalize_query(raw)
    query_hash = hash_normalized_query(normalized) if normalized else ""
    drug_entities, drug_actions = extract_drug_signature(raw)

    if len(normalized) < 4:
        return GuardrailDecision(
            cacheable=False,
            normalized_query=normalized,
            query_hash=query_hash,
            allow_semantic=False,
            bypass_reason="TOO_SHORT",
            drug_entities=drug_entities,
            drug_actions=drug_actions,
        )

    if len(raw) > 300:
        return GuardrailDecision(
            cacheable=False,
            normalized_query=normalized,
            query_hash=query_hash,
            allow_semantic=False,
            bypass_reason="TOO_LONG",
            drug_entities=drug_entities,
            drug_actions=drug_actions,
        )

    if _RED_FLAG_RE.search(raw):
        return GuardrailDecision(
            cacheable=False,
            normalized_query=normalized,
            query_hash=query_hash,
            allow_semantic=False,
            bypass_reason="RED_FLAG",
            drug_entities=drug_entities,
            drug_actions=drug_actions,
        )

    if _SPECIAL_POPULATION_RE.search(raw):
        return GuardrailDecision(
            cacheable=False,
            normalized_query=normalized,
            query_hash=query_hash,
            allow_semantic=False,
            bypass_reason="SPECIAL_POPULATION",
            drug_entities=drug_entities,
            drug_actions=drug_actions,
        )

    if _REALTIME_OR_PRIVATE_RE.search(raw):
        return GuardrailDecision(
            cacheable=False,
            normalized_query=normalized,
            query_hash=query_hash,
            allow_semantic=False,
            bypass_reason="REALTIME_OR_PRIVATE",
            drug_entities=drug_entities,
            drug_actions=drug_actions,
        )

    # L2 语义缓存要求归一化后长度 >= 6，避免过短提问发生模糊误命中
    allow_semantic = len(normalized) >= 6
    return GuardrailDecision(
        cacheable=True,
        normalized_query=normalized,
        query_hash=query_hash,
        allow_semantic=allow_semantic,
        bypass_reason=None,
        drug_entities=drug_entities,
        drug_actions=drug_actions,
    )


def _parse_csv_set(raw: str | None) -> set[str]:
    if not raw:
        return set()
    return {item.strip() for item in str(raw).split(",") if item.strip()}


def is_semantic_candidate_safe(
    decision: GuardrailDecision,
    cached_category: str,
    cached_drug_entities_csv: str | None,
    cached_drug_actions_csv: str | None,
) -> bool:
    """L2 语义召回后的二次实体安全护栏：防止药品名或禁忌维度张冠李戴。"""
    q_drugs = set(decision.drug_entities)
    q_actions = set(decision.drug_actions)
    c_drugs = _parse_csv_set(cached_drug_entities_csv)
    c_actions = _parse_csv_set(cached_drug_actions_csv)

    # 任一方涉及药品咨询或命中 DRUG_MANUAL 缓存时，严格要求核心药名与关键动作维度一致
    if cached_category == "DRUG_MANUAL" or q_drugs or c_drugs:
        if not q_drugs or q_drugs != c_drugs:
            return False
        # 若任一方指定了用药动作/禁忌维度（如喝酒 vs 牛奶、饭前 vs 饭后），则维度集合必须完全一致
        if q_actions != c_actions:
            return False

    return True
