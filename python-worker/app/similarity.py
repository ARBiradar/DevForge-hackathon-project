import math
import re
from collections import Counter
from typing import List
from app.schemas import SimilarityPair, SimilarityResponse, TaskTextItem

_TOKEN_RE = re.compile(r"[a-z0-9_]+")


def _tokenize(text: str) -> List[str]:
    return _TOKEN_RE.findall(text.lower())


def _cosine_tfidf(tokens_a: List[str], tokens_b: List[str], idf: dict[str, float]) -> float:
    if not tokens_a or not tokens_b:
        return 0.0
    ca, cb = Counter(tokens_a), Counter(tokens_b)
    wa = {t: (cnt / len(tokens_a)) * idf.get(t, 1.0) for t, cnt in ca.items()}
    wb = {t: (cnt / len(tokens_b)) * idf.get(t, 1.0) for t, cnt in cb.items()}
    dot = sum(wa[t] * wb.get(t, 0.0) for t in wa)
    norm_a = math.sqrt(sum(v * v for v in wa.values()))
    norm_b = math.sqrt(sum(v * v for v in wb.values()))
    if norm_a == 0.0 or norm_b == 0.0:
        return 0.0
    return dot / (norm_a * norm_b)


def _jaccard(files_a: List[str], files_b: List[str]) -> float:
    sa, sb = set(files_a), set(files_b)
    if not sa and not sb:
        return 0.0
    union = sa | sb
    return len(sa & sb) / len(union) if union else 0.0


def compute_similarity_matrix(tasks: List[TaskTextItem], threshold: float) -> SimilarityResponse:
    tokenized = [_tokenize(t.text) for t in tasks]
    n_docs = max(len(tasks), 1)
    df: Counter[str] = Counter()
    for toks in tokenized:
        df.update(set(toks))
    idf = {term: math.log((1.0 + n_docs) / (1.0 + freq)) + 1.0 for term, freq in df.items()}

    pairs: List[SimilarityPair] = []
    for i in range(len(tasks)):
        for j in range(i + 1, len(tasks)):
            cos = _cosine_tfidf(tokenized[i], tokenized[j], idf)
            struct = _jaccard(tasks[i].affected_files, tasks[j].affected_files)
            combined = round(0.65 * cos + 0.35 * struct, 4)
            pairs.append(
                SimilarityPair(
                    task_a_id=tasks[i].task_id,
                    task_b_id=tasks[j].task_id,
                    cosine_score=round(cos, 4),
                    structural_score=round(struct, 4),
                    combined_score=combined,
                    is_duplicate=combined >= threshold,
                )
            )
    return SimilarityResponse(pairs=pairs)
