"""智慧医疗 RAG 系统毕设评测脚本（Recall@K / MRR / 检索耗时 / 无RAG vs 有RAG 对比）。

使用示例（在 smart_medical_agent 目录下）：
1. 仅评测向量检索质量（Recall@1 / Recall@3 / Recall@4 / MRR / 关键事实覆盖率 / 平均耗时）：
   uv run python eval/run_rag_eval.py --mode retrieval

2. 同时运行“无 RAG（纯 DeepSeek）vs. 有 RAG（Chroma 检索增强）”对比实验（可指定条数节省 Token）：
   uv run python eval/run_rag_eval.py --mode compare --limit 10

3. 直接评测线上正在使用的 Chroma 集合（不重新建评测临时索引）：
   uv run python eval/run_rag_eval.py --mode retrieval --use-live-db
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
import statistics
import sys
import tempfile
import time
from pathlib import Path
from typing import Any

from dotenv import load_dotenv

# 确保可直接 python eval/run_rag_eval.py 运行
AGENT_ROOT = Path(__file__).resolve().parent.parent
if str(AGENT_ROOT) not in sys.path:
    sys.path.insert(0, str(AGENT_ROOT))

load_dotenv(AGENT_ROOT / ".env")

from langchain.chat_models import init_chat_model  # noqa: E402
from langchain_core.messages import HumanMessage, SystemMessage  # noqa: E402

from app.rag.embeddings import is_embedding_configured  # noqa: E402
from app.rag.vector_store import MedicalKnowledgeStore, get_knowledge_store  # noqa: E402

EVAL_DIR = Path(__file__).resolve().parent
DATASET_PATH = EVAL_DIR / "eval_dataset.json"
SEED_KNOWLEDGE_DIR = (
    AGENT_ROOT.parent
    / "smart_medical_system"
    / "src"
    / "main"
    / "resources"
    / "knowledge"
)

FOLDER_TO_CATEGORY = {
    "triage_guide": "TRIAGE_GUIDE",
    "drug_manual": "DRUG_MANUAL",
    "hospital_guide": "HOSPITAL_GUIDE",
}


def load_seed_documents() -> list[dict[str, Any]]:
    docs: list[dict[str, Any]] = []
    doc_id = 1
    for folder, category in FOLDER_TO_CATEGORY.items():
        folder_path = SEED_KNOWLEDGE_DIR / folder
        if not folder_path.exists():
            continue
        for md_file in sorted(folder_path.glob("*.md")):
            content = md_file.read_text(encoding="utf-8").strip()
            if not content:
                continue
            title = md_file.stem
            for line in content.splitlines():
                if line.strip().startswith("# "):
                    title = line.strip()[2:].strip()
                    break
            docs.append(
                {
                    "doc_id": doc_id,
                    "title": title,
                    "category": category,
                    "source": f"{folder}/{md_file.name}",
                    "content": content,
                }
            )
            doc_id += 1
    return docs


def _doc_matches_expected(hit: dict[str, Any], expected_doc_keywords: list[str]) -> bool:
    haystack = f"{hit.get('title', '')} {hit.get('source', '')} {hit.get('section', '')}"
    return any(kw in haystack for kw in expected_doc_keywords)


def _keyword_coverage(text: str, expected_fact_keywords: list[str]) -> float:
    if not expected_fact_keywords:
        return 1.0
    compact = (text or "").replace(" ", "")
    matched = sum(1 for kw in expected_fact_keywords if kw.replace(" ", "") in compact)
    return matched / len(expected_fact_keywords)


async def evaluate_retrieval(
    store: MedicalKnowledgeStore,
    dataset: list[dict[str, Any]],
    top_k: int,
    min_score: float,
) -> dict[str, Any]:
    per_case: list[dict[str, Any]] = []
    latencies_ms: list[float] = []

    for item in dataset:
        t0 = time.perf_counter()
        hits = await store.search(
            query=item["query"],
            category=None,  # 全局跨分类检索，严格检验向量召回精度
            top_k=top_k,
            min_score=min_score,
        )
        elapsed_ms = (time.perf_counter() - t0) * 1000.0
        latencies_ms.append(elapsed_ms)

        first_match_rank: int | None = None
        for rank, h in enumerate(hits, start=1):
            if _doc_matches_expected(h, item["expected_doc_keywords"]):
                first_match_rank = rank
                break

        combined_content = "\n".join(h.get("content", "") for h in hits)
        fact_cov = _keyword_coverage(combined_content, item["expected_fact_keywords"])

        per_case.append(
            {
                "id": item["id"],
                "category": item["category"],
                "query": item["query"],
                "latency_ms": round(elapsed_ms, 1),
                "hit_count": len(hits),
                "top1_score": hits[0]["score"] if hits else 0.0,
                "top1_title": hits[0]["title"] if hits else "",
                "first_match_rank": first_match_rank,
                "recall_at_1": 1 if first_match_rank == 1 else 0,
                "recall_at_3": 1 if (first_match_rank is not None and first_match_rank <= 3) else 0,
                "recall_at_k": 1 if (first_match_rank is not None and first_match_rank <= top_k) else 0,
                "rr": round(1.0 / first_match_rank, 4) if first_match_rank else 0.0,
                "fact_coverage": round(fact_cov, 4),
                "hits": hits,
            }
        )

    def _agg(rows: list[dict[str, Any]]) -> dict[str, Any]:
        n = len(rows) or 1
        lats = [r["latency_ms"] for r in rows]
        p95_idx = min(len(lats) - 1, max(0, int(len(lats) * 0.95) - 1)) if lats else 0
        return {
            "count": len(rows),
            "recall_at_1": round(sum(r["recall_at_1"] for r in rows) / n, 4),
            "recall_at_3": round(sum(r["recall_at_3"] for r in rows) / n, 4),
            f"recall_at_{top_k}": round(sum(r["recall_at_k"] for r in rows) / n, 4),
            "mrr": round(sum(r["rr"] for r in rows) / n, 4),
            "avg_fact_coverage": round(sum(r["fact_coverage"] for r in rows) / n, 4),
            "avg_latency_ms": round(statistics.mean(lats), 1) if lats else 0.0,
            "p95_latency_ms": round(sorted(lats)[p95_idx], 1) if lats else 0.0,
        }

    by_category = {}
    for cat in ("TRIAGE_GUIDE", "DRUG_MANUAL", "HOSPITAL_GUIDE"):
        cat_rows = [r for r in per_case if r["category"] == cat]
        if cat_rows:
            by_category[cat] = _agg(cat_rows)

    return {
        "top_k": top_k,
        "min_score": min_score,
        "overall": _agg(per_case),
        "by_category": by_category,
        "cases": per_case,
    }


async def evaluate_llm_comparison(
    retrieval_report: dict[str, Any],
    dataset_map: dict[str, dict[str, Any]],
) -> dict[str, Any]:
    api_key = os.getenv("DEEPSEEK_API_KEY")
    if not api_key or api_key.startswith("your-"):
        raise RuntimeError("运行 compare 模式需要在 smart_medical_agent/.env 中配置 DEEPSEEK_API_KEY。")

    model = init_chat_model(
        model=os.getenv("DEEPSEEK_MODEL", "deepseek-flash"),
        model_provider="deepseek",
        api_key=api_key,
        base_url=os.getenv("DEEPSEEK_BASE_URL", "https://api.deepseek.com"),
    )

    base_sys = (
        "你是本院智慧医疗导诊助手，请简洁、专业、准确地回答患者问题。"
        "若不确定本院具体收费、楼层或规则，请勿编造。"
    )

    comparisons: list[dict[str, Any]] = []
    for case in retrieval_report["cases"]:
        q = case["query"]
        expected_facts = dataset_map[case["id"]]["expected_fact_keywords"]

        # 1. 无 RAG 基线回答
        resp_no_rag = await model.ainvoke(
            [SystemMessage(content=base_sys), HumanMessage(content=q)]
        )
        ans_no_rag = str(resp_no_rag.content or "").strip()
        cov_no_rag = _keyword_coverage(ans_no_rag, expected_facts)

        # 2. 有 RAG 检索增强回答
        context_blocks = "\n\n---\n\n".join(
            f"[来源：{h['title']} - {h['section']} | 相似度 {h['score']}]\n{h['content']}"
            for h in case["hits"]
        )
        rag_sys = (
            base_sys
            + "\n请严格结合以下从本院权威知识库检索到的参考资料作答，突出关键数值、时间与安全红线：\n\n"
            + (context_blocks or "（未检索到相关资料）")
        )
        resp_rag = await model.ainvoke(
            [SystemMessage(content=rag_sys), HumanMessage(content=q)]
        )
        ans_rag = str(resp_rag.content or "").strip()
        cov_rag = _keyword_coverage(ans_rag, expected_facts)

        comparisons.append(
            {
                "id": case["id"],
                "category": case["category"],
                "query": q,
                "expected_fact_keywords": expected_facts,
                "no_rag_fact_coverage": round(cov_no_rag, 4),
                "with_rag_fact_coverage": round(cov_rag, 4),
                "no_rag_answer": ans_no_rag,
                "with_rag_answer": ans_rag,
            }
        )

    n = len(comparisons) or 1
    avg_no_rag = round(sum(c["no_rag_fact_coverage"] for c in comparisons) / n, 4)
    avg_with_rag = round(sum(c["with_rag_fact_coverage"] for c in comparisons) / n, 4)

    return {
        "evaluated_cases": len(comparisons),
        "avg_fact_coverage_no_rag": avg_no_rag,
        "avg_fact_coverage_with_rag": avg_with_rag,
        "absolute_gain": round(avg_with_rag - avg_no_rag, 4),
        "cases": comparisons,
    }


def render_markdown_report(
    retrieval_report: dict[str, Any],
    compare_report: dict[str, Any] | None,
) -> str:
    top_k = retrieval_report["top_k"]
    ov = retrieval_report["overall"]
    lines = [
        "# Smart Medical RAG 系统实验评测报告",
        "",
        f"- 检索配置：`Top-K = {top_k}`，`余弦相似度阈值 = {retrieval_report['min_score']}`",
        f"- 测试集规模：`{ov['count']}` 题（涵盖临床分诊红旗、院内药品说明书、本院就医与检查规则）",
        "",
        "## 一、向量检索质量总览（按分类统计）",
        "",
        f"| 评测维度 | 样本数 | Recall@1 | Recall@3 | Recall@{top_k} | MRR | 关键事实召回率 | 平均耗时 (ms) | P95 耗时 (ms) |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|",
        (
            f"| **全量汇总** | {ov['count']} | {ov['recall_at_1']*100:.1f}% | {ov['recall_at_3']*100:.1f}% "
            f"| {ov[f'recall_at_{top_k}']*100:.1f}% | {ov['mrr']:.4f} | {ov['avg_fact_coverage']*100:.1f}% "
            f"| {ov['avg_latency_ms']:.1f} | {ov['p95_latency_ms']:.1f} |"
        ),
    ]
    cat_names = {
        "TRIAGE_GUIDE": "临床分诊指南",
        "DRUG_MANUAL": "院内药品说明书",
        "HOSPITAL_GUIDE": "本院就医指南",
    }
    for cat, stats in retrieval_report["by_category"].items():
        lines.append(
            f"| {cat_names.get(cat, cat)} | {stats['count']} | {stats['recall_at_1']*100:.1f}% "
            f"| {stats['recall_at_3']*100:.1f}% | {stats[f'recall_at_{top_k}']*100:.1f}% "
            f"| {stats['mrr']:.4f} | {stats['avg_fact_coverage']*100:.1f}% "
            f"| {stats['avg_latency_ms']:.1f} | {stats['p95_latency_ms']:.1f} |"
        )

    if compare_report:
        lines.extend(
            [
                "",
                "## 二、无 RAG（纯 LLM）vs. 有 RAG（Chroma 增强）回答事实覆盖对比",
                "",
                "| 对比模式 | 评测题数 | 关键医学/院内事实覆盖率 |",
                "|---|---:|---:|",
                f"| 无 RAG（纯 DeepSeek 基线） | {compare_report['evaluated_cases']} | {compare_report['avg_fact_coverage_no_rag']*100:.1f}% |",
                f"| **有 RAG（Chroma + 百炼 Embedding）** | {compare_report['evaluated_cases']} | **{compare_report['avg_fact_coverage_with_rag']*100:.1f}%** |",
                f"| **相对提升（绝对增量）** | - | **+{compare_report['absolute_gain']*100:.1f}%** |",
                "",
                "### 典型对比样例明细",
                "",
                "| 题号 | 分类 | 患者提问 | 无 RAG 覆盖率 | 有 RAG 覆盖率 |",
                "|---|---|---|---:|---:|",
            ]
        )
        for c in compare_report["cases"]:
            lines.append(
                f"| {c['id']} | {cat_names.get(c['category'], c['category'])} | {c['query']} "
                f"| {c['no_rag_fact_coverage']*100:.0f}% | {c['with_rag_fact_coverage']*100:.0f}% |"
            )

    lines.extend(["", "## 三、逐题检索命中明细", "", "| 题号 | 分类 | 首位命中排名 | Top-1 相似度 | 事实召回率 | 耗时 (ms) | Top-1 文档 |", "|---|---|---:|---:|---:|---:|---|"])
    for r in retrieval_report["cases"]:
        rank_str = str(r["first_match_rank"]) if r["first_match_rank"] else "未命中"
        lines.append(
            f"| {r['id']} | {cat_names.get(r['category'], r['category'])} | {rank_str} "
            f"| {r['top1_score']*100:.1f}% | {r['fact_coverage']*100:.0f}% | {r['latency_ms']:.1f} | {r['top1_title']} |"
        )

    return "\n".join(lines) + "\n"


async def main() -> None:
    parser = argparse.ArgumentParser(description="智慧医疗 RAG 评测脚本")
    parser.add_argument("--mode", choices=["retrieval", "compare"], default="retrieval")
    parser.add_argument("--top-k", type=int, default=4)
    parser.add_argument("--min-score", type=float, default=0.35)
    parser.add_argument("--limit", type=int, default=0, help="限制评测题数（0 表示全部 30 题）")
    parser.add_argument("--use-live-db", action="store_true", help="直接评测现有 db/chroma 集合")
    args = parser.parse_args()

    if not is_embedding_configured():
        print("错误：尚未配置 EMBEDDING_API_KEY。请先在 smart_medical_agent/.env 中填写阿里云百炼 API Key。")
        sys.exit(1)

    dataset = json.loads(DATASET_PATH.read_text(encoding="utf-8"))
    if args.limit and args.limit > 0:
        dataset = dataset[: args.limit]
    dataset_map = {d["id"]: d for d in dataset}

    tmp_dir_ctx = None
    if args.use_live_db:
        store = get_knowledge_store()
        stats = await store.get_stats()
        print(f"使用线上 Chroma 集合: {stats['total_chunks']} 个切片 / {stats['indexed_documents']} 篇文档")
    else:
        tmp_dir_ctx = tempfile.TemporaryDirectory()
        store = MedicalKnowledgeStore(
            persist_dir=tmp_dir_ctx.name,
            collection_name="smart_medical_eval",
        )
        seed_docs = load_seed_documents()
        print(f"正在向临时 Chroma 评测库构建 {len(seed_docs)} 篇内置种子文档向量索引...")
        rebuild_res = await store.rebuild_all(seed_docs)
        print(
            f"索引构建完成：成功 {rebuild_res['success_count']} 篇，失败 {rebuild_res['failed_count']} 篇，"
            f"总切片 {rebuild_res['total_chunks']} 个"
        )

    try:
        print(f"开始执行 {len(dataset)} 题向量检索评测 (Top-K={args.top_k}, min_score={args.min_score})...")
        retrieval_report = await evaluate_retrieval(store, dataset, args.top_k, args.min_score)

        compare_report = None
        if args.mode == "compare":
            print("开始执行“无 RAG vs. 有 RAG”大模型生成对比评测...")
            compare_report = await evaluate_llm_comparison(retrieval_report, dataset_map)

        md_report = render_markdown_report(retrieval_report, compare_report)
        md_path = EVAL_DIR / "rag_eval_report.md"
        json_path = EVAL_DIR / "rag_eval_report.json"
        md_path.write_text(md_report, encoding="utf-8")

        # JSON 报告去掉冗长全文 content 以保持轻量可读
        compact_retrieval = {
            **retrieval_report,
            "cases": [{k: v for k, v in c.items() if k != "hits"} for c in retrieval_report["cases"]],
        }
        json_path.write_text(
            json.dumps(
                {"retrieval": compact_retrieval, "comparison": compare_report},
                ensure_ascii=False,
                indent=2,
            ),
            encoding="utf-8",
        )

        print("\n" + md_report)
        print(f"评测报告已保存至：\n- {md_path}\n- {json_path}")
    finally:
        if tmp_dir_ctx is not None:
            store._collection = None
            store._client = None
            try:
                tmp_dir_ctx.cleanup()
            except OSError:
                pass


if __name__ == "__main__":
    asyncio.run(main())
