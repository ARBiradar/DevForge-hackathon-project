export interface UserSession {
  username: string;
  role: string;
}

export interface RepositoryItem {
  id: string;
  name: string;
  sourceUrl: string;
  commitHash: string;
  language: string | null;
  framework: string | null;
  licenseSpdx: string | null;
  licenseWarning: boolean;
  status: string;
  rejectionReason: string | null;
  baselinePassed: number;
  baselineFailed: number;
  coveragePercent: number;
  lineCount: number;
  taskCountsByState?: Record<string, number>;
  codeMapJson?: string;
  analysisJson?: string;
  createdAt: string;
}

export interface PipelineRunItem {
  id: string;
  repositoryId: string;
  initiatedBy: string;
  status: string;
  currentStep: string;
  llmProvider: string;
  llmModel: string;
  sandboxMode: string;
  sandboxImageDigest: string;
  workerSchemaVersion: string | null;
  budgetCapUsd: number;
  totalCostUsd: number;
  requestedTasks: number;
  logsText: string;
  errorMessage: string | null;
  startedAt: string;
  completedAt: string | null;
}

export interface ChallengeTaskItem {
  id: string;
  runId: string;
  externalTaskId: string;
  taskType: string;
  title: string;
  description: string;
  requirementsJson: string;
  acceptanceCriteriaJson: string;
  affectedFilesJson: string;
  hintsJson: string | null;
  difficultyLabel: string;
  difficultyScore: number;
  difficultyComponentsJson: string | null;
  qualityScore: number;
  maxSimilarityScore: number;
  duplicateOfTaskId: string | null;
  state: string;
  rejectionReason: string | null;
  promptVersion: string | null;
  createdAt: string;
}

export interface MetricsSummary {
  totalRepositories: number;
  totalRuns: number;
  totalTasks: number;
  publishedTasks: number;
  rejectedTasks: number;
  duplicateTasks: number;
  initialBuildSuccessCount: number;
  initialBuildRatePercent: number;
  validationYieldPercent: number;
  duplicateRatePercent: number;
  regressionPassedReports: number;
  totalValidationReports: number;
  averageMutationScore: number;
  averageValidationDurationMs: number;
  totalLlmSpendUsd: number;
  averageCostPerPublishedTaskUsd: number;
  typeDistribution: Record<string, number>;
  difficultyDistribution: Record<string, number>;
  rejectionReasonCounts: Record<string, number>;
  benchmarkSuitesCount: number;
}

const API_BASE = '/api/v1';

let unauthorizedHandler: (() => void) | null = null;
export function setUnauthorizedHandler(fn: (() => void) | null) {
  unauthorizedHandler = fn;
}

function readCookie(name: string): string | null {
  if (typeof document === 'undefined' || !document.cookie) return null;
  const prefix = `${name}=`;
  for (const part of document.cookie.split(';')) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.slice(prefix.length));
    }
  }
  return null;
}

async function request<T>(path: string, _unusedToken: string | null, options: RequestInit = {}): Promise<T> {
  const method = (options.method || 'GET').toUpperCase();
  const headers: Record<string, string> = {
    'X-DevForge-Client': 'spa',
    ...(options.headers as Record<string, string> | undefined),
  };
  if (method !== 'GET' && method !== 'HEAD') {
    const xsrf = readCookie('XSRF-TOKEN');
    if (xsrf) {
      headers['X-XSRF-TOKEN'] = xsrf;
    }
  }
  if (!(options.body instanceof FormData) && !headers['Content-Type']) {
    headers['Content-Type'] = 'application/json';
  }
  const resp = await fetch(`${API_BASE}${path}`, {
    credentials: 'include',
    ...options,
    headers,
  });
  if (resp.status === 401 && path !== '/auth/login' && path !== '/auth/session' && unauthorizedHandler) {
    unauthorizedHandler();
    throw new Error('Session expired. Please sign in again.');
  }
  if (!resp.ok) {
    let errText = `HTTP ${resp.status}`;
    try {
      const data = await resp.json();
      if (data?.error) errText = data.error;
    } catch {
      // ignore non-json error body
    }
    throw new Error(errText);
  }
  if (resp.status === 204) {
    return undefined as T;
  }
  return resp.json();
}

export const api = {
  getSession: () => request<UserSession>('/auth/session', null),
  login: (username: string, password: string) =>
    request<UserSession>('/auth/login', null, {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    }),
  logout: () =>
    request<{ status: string }>('/auth/logout', null, {
      method: 'POST',
    }),
  listRepos: (token: string) => request<RepositoryItem[]>('/repositories', token),
  getRepo: (token: string, id: string) => request<RepositoryItem>(`/repositories/${id}`, token),
  ingestGit: (token: string, sourceUrl: string, branch?: string, commitHash?: string) =>
    request<RepositoryItem>('/repositories/ingest/git', token, {
      method: 'POST',
      body: JSON.stringify({ sourceUrl, branch: branch || null, commitHash: commitHash || null }),
    }),
  ingestZip: (token: string, file: File) => {
    const fd = new FormData();
    fd.append('file', file);
    return request<RepositoryItem>('/repositories/ingest/zip', token, { method: 'POST', body: fd });
  },
  analyzeRepo: (token: string, id: string) =>
    request<RepositoryItem>(`/repositories/${id}/analyze`, token, { method: 'POST' }),
  deleteRepo: (token: string, id: string) =>
    request<void>(`/repositories/${id}`, token, { method: 'DELETE' }),
  startRun: (token: string, repoId: string, body: Record<string, unknown>) =>
    request<PipelineRunItem>(`/repositories/${repoId}/runs`, token, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listRuns: (token: string) => request<PipelineRunItem[]>('/runs', token),
  getRunDetail: (token: string, id: string) => request<Record<string, unknown>>(`/runs/${id}`, token),
  resumeRun: (token: string, id: string) =>
    request<PipelineRunItem>(`/runs/${id}/resume`, token, { method: 'POST' }),
  listTasks: (token: string, params?: { state?: string; type?: string; difficulty?: string }) => {
    const q = new URLSearchParams();
    if (params?.state) q.set('state', params.state);
    if (params?.type) q.set('type', params.type);
    if (params?.difficulty) q.set('difficulty', params.difficulty);
    const qs = q.toString();
    return request<ChallengeTaskItem[]>(`/tasks${qs ? `?${qs}` : ''}`, token);
  },
  getTaskDetail: (token: string, id: string, includeReview = false) =>
    request<Record<string, unknown>>(`/tasks/${id}${includeReview ? '?includeReview=true' : ''}`, token),
  approveTask: (token: string, id: string, approved: boolean, reason?: string) =>
    request<ChallengeTaskItem>(`/tasks/${id}/approve`, token, {
      method: 'POST',
      body: JSON.stringify({ approved, reason }),
    }),
  publishTask: (token: string, id: string) =>
    request<Record<string, unknown>>(`/tasks/${id}/publish`, token, { method: 'POST' }),
  reproduceTask: (token: string, id: string) =>
    request<Record<string, unknown>>(`/tasks/${id}/reproduce`, token, { method: 'POST' }),
  getMetrics: (token: string) => request<MetricsSummary>('/metrics', token),
  listBenchmarks: (token: string) => request<Record<string, unknown>[]>('/benchmarks', token),
  runBenchmark: (token: string, body: Record<string, unknown>) =>
    request<Record<string, unknown>>('/benchmarks', token, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  downloadZip: async (_token: string, taskId: string, kind: 'full' | 'public') => {
    const resp = await fetch(`${API_BASE}/tasks/${taskId}/export/${kind}`, {
      credentials: 'include',
    });
    if (!resp.ok) throw new Error(`Download failed (${resp.status})`);
    const blob = await resp.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `challenge-${taskId}-${kind}.zip`;
    a.click();
    URL.revokeObjectURL(url);
  },
};
