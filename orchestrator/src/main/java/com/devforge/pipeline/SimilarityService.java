package com.devforge.pipeline;

import com.devforge.adapter.PythonWorkerAdapter;
import com.devforge.domain.ChallengeTask;
import com.devforge.domain.SimilarityEdge;
import com.devforge.repository.ChallengeTaskRepository;
import com.devforge.repository.SimilarityEdgeRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Computes pairwise similarity (TF-IDF cosine + structural affected-file Jaccard) (FR-050, FR-017).
 * Delegates to Python Worker when available, with deterministic Java fallback so Java pipelines remain independent (ARC-002).
 */
@Service
public class SimilarityService {
    private final PythonWorkerAdapter pythonWorker;
    private final SimilarityEdgeRepository similarityRepository;
    private final ChallengeTaskRepository taskRepository;
    private final ObjectMapper objectMapper;

    public SimilarityService(
            PythonWorkerAdapter pythonWorker,
            SimilarityEdgeRepository similarityRepository,
            ChallengeTaskRepository taskRepository,
            ObjectMapper objectMapper
    ) {
        this.pythonWorker = pythonWorker;
        this.similarityRepository = similarityRepository;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public List<SimilarityEdge> analyzeAndMarkDuplicates(UUID runId, List<ChallengeTask> tasks, double threshold) {
        if (tasks.size() < 2) {
            return List.of();
        }
        List<SimilarityEdge> edges = computeEdges(runId, tasks, threshold);
        similarityRepository.saveAll(edges);

        Map<String, ChallengeTask> byExtId = new LinkedHashMap<>();
        for (ChallengeTask t : tasks) {
            byExtId.put(t.getExternalTaskId(), t);
        }

        for (SimilarityEdge edge : edges) {
            ChallengeTask a = byExtId.get(edge.getTaskAId());
            ChallengeTask b = byExtId.get(edge.getTaskBId());
            if (a != null && edge.getCombinedScore() > a.getMaxSimilarityScore()) {
                a.setMaxSimilarityScore(edge.getCombinedScore());
            }
            if (b != null) {
                if (edge.getCombinedScore() > b.getMaxSimilarityScore()) {
                    b.setMaxSimilarityScore(edge.getCombinedScore());
                }
                if (edge.isDuplicate() && !"REJECTED".equals(b.getState())) {
                    b.setState("REJECTED");
                    b.setDuplicateOfTaskId(a != null ? a.getExternalTaskId() : edge.getTaskAId());
                    b.setRejectionReason(String.format("Duplicate of %s (similarity=%.3f >= threshold=%.2f)",
                            edge.getTaskAId(), edge.getCombinedScore(), threshold));
                }
            }
        }
        taskRepository.saveAll(tasks);
        return edges;
    }

    private List<SimilarityEdge> computeEdges(UUID runId, List<ChallengeTask> tasks, double threshold) {
        if (pythonWorker.isWorkerHealthy()) {
            try {
                List<Map<String, Object>> payload = new ArrayList<>();
                for (ChallengeTask t : tasks) {
                    payload.add(Map.of(
                            "task_id", t.getExternalTaskId(),
                            "text", t.getTitle() + " " + t.getDescription() + " " + t.getRequirementsJson(),
                            "affected_files", readFiles(t.getAffectedFilesJson())
                    ));
                }
                JsonNode resp = pythonWorker.computeSimilarityRemote(payload, threshold);
                List<SimilarityEdge> remoteEdges = new ArrayList<>();
                for (JsonNode p : resp.path("pairs")) {
                    SimilarityEdge e = new SimilarityEdge();
                    e.setRunId(runId);
                    e.setTaskAId(p.path("task_a_id").asText());
                    e.setTaskBId(p.path("task_b_id").asText());
                    e.setCosineScore(p.path("cosine_score").asDouble());
                    e.setStructuralScore(p.path("structural_score").asDouble());
                    e.setCombinedScore(p.path("combined_score").asDouble());
                    e.setDuplicate(p.path("is_duplicate").asBoolean());
                    remoteEdges.add(e);
                }
                return remoteEdges;
            } catch (Exception ignored) {
            }
        }
        return computeLocalFallback(runId, tasks, threshold);
    }

    public List<SimilarityEdge> computeLocalFallback(UUID runId, List<ChallengeTask> tasks, double threshold) {
        List<List<String>> tokens = new ArrayList<>();
        List<Set<String>> files = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();

        for (ChallengeTask t : tasks) {
            List<String> toks = tokenize(t.getTitle() + " " + t.getDescription() + " " + t.getRequirementsJson());
            tokens.add(toks);
            files.add(new HashSet<>(readFiles(t.getAffectedFilesJson())));
            for (String unique : new HashSet<>(toks)) {
                df.merge(unique, 1, Integer::sum);
            }
        }

        int nDocs = Math.max(tasks.size(), 1);
        Map<String, Double> idf = new HashMap<>();
        df.forEach((term, freq) -> idf.put(term, Math.log((1.0 + nDocs) / (1.0 + freq)) + 1.0));

        List<SimilarityEdge> edges = new ArrayList<>();
        for (int i = 0; i < tasks.size(); i++) {
            for (int j = i + 1; j < tasks.size(); j++) {
                double cos = cosine(tokens.get(i), tokens.get(j), idf);
                double struct = jaccard(files.get(i), files.get(j));
                double combined = Math.round((0.65 * cos + 0.35 * struct) * 10000.0) / 10000.0;
                SimilarityEdge edge = new SimilarityEdge();
                edge.setRunId(runId);
                edge.setTaskAId(tasks.get(i).getExternalTaskId());
                edge.setTaskBId(tasks.get(j).getExternalTaskId());
                edge.setCosineScore(Math.round(cos * 10000.0) / 10000.0);
                edge.setStructuralScore(Math.round(struct * 10000.0) / 10000.0);
                edge.setCombinedScore(combined);
                edge.setDuplicate(combined >= threshold);
                edges.add(edge);
            }
        }
        return edges;
    }

    private List<String> readFiles(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static List<String> tokenize(String text) {
        String clean = text.toLowerCase().replaceAll("[^a-z0-9_]+", " ").trim();
        if (clean.isEmpty()) return List.of();
        return Arrays.asList(clean.split("\\s+"));
    }

    private static double cosine(List<String> a, List<String> b, Map<String, Double> idf) {
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        Map<String, Double> wa = weights(a, idf);
        Map<String, Double> wb = weights(b, idf);
        double dot = 0.0, na = 0.0, nb = 0.0;
        for (var e : wa.entrySet()) {
            na += e.getValue() * e.getValue();
            dot += e.getValue() * wb.getOrDefault(e.getKey(), 0.0);
        }
        for (double v : wb.values()) nb += v * v;
        if (na == 0.0 || nb == 0.0) return 0.0;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    private static Map<String, Double> weights(List<String> tokens, Map<String, Double> idf) {
        Map<String, Integer> counts = new HashMap<>();
        tokens.forEach(t -> counts.merge(t, 1, Integer::sum));
        Map<String, Double> w = new HashMap<>();
        counts.forEach((k, c) -> w.put(k, (c / (double) tokens.size()) * idf.getOrDefault(k, 1.0)));
        return w;
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) return 0.0;
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        Set<String> inter = new HashSet<>(a);
        inter.retainAll(b);
        return union.isEmpty() ? 0.0 : (double) inter.size() / union.size();
    }
}
