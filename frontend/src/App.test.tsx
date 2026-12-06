import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import App from './App';

describe('DevForge Dashboard', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it('renders login gate when unauthenticated', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ error: 'Unauthorized' }), { status: 401 })));
    render(<App />);
    expect(screen.getByText(/DevForge Platform/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Sign In/i })).toBeInTheDocument();
  });

  it('signs in via HttpOnly session cookie without localStorage tokens and displays metrics', async () => {
    const fetchMock = vi.fn(async (url: string) => {
      if (url.endsWith('/auth/session')) {
        return new Response(JSON.stringify({ error: 'Unauthorized' }), { status: 401 });
      }
      if (url.endsWith('/auth/login')) {
        return new Response(JSON.stringify({ username: 'admin', role: 'ADMIN' }), { status: 200 });
      }
      if (url.endsWith('/repositories')) {
        return new Response(JSON.stringify([
          {
            id: 'r1',
            name: 'shop-service',
            sourceUrl: 'https://github.com/example/shop',
            commitHash: 'abc1234567890',
            language: 'java',
            framework: 'Spring Boot 3.4.2',
            licenseSpdx: 'MIT',
            licenseWarning: false,
            status: 'ANALYZED',
            rejectionReason: null,
            baselinePassed: 32,
            baselineFailed: 0,
            coveragePercent: 90,
            lineCount: 450,
            taskCountsByState: { PUBLISHED: 3 },
            ownerUsername: 'admin',
            createdAt: '2026-11-30T00:00:00Z',
          },
        ]), { status: 200 });
      }
      if (url.endsWith('/metrics')) {
        return new Response(JSON.stringify({
          totalRepositories: 1,
          totalRuns: 1,
          totalTasks: 3,
          publishedTasks: 3,
          rejectedTasks: 0,
          duplicateTasks: 0,
          initialBuildSuccessCount: 3,
          initialBuildRatePercent: 100,
          validationYieldPercent: 100,
          duplicateRatePercent: 0,
          regressionPassedReports: 3,
          totalValidationReports: 3,
          averageMutationScore: 85,
          averageValidationDurationMs: 4200,
          totalLlmSpendUsd: 0.12,
          averageCostPerPublishedTaskUsd: 0.04,
          typeDistribution: { FEATURE: 2, BUG_FIX: 1 },
          difficultyDistribution: { MEDIUM: 3 },
          rejectionReasonCounts: {},
          benchmarkSuitesCount: 1,
        }), { status: 200 });
      }
      return new Response(JSON.stringify([]), { status: 200 });
    });
    vi.stubGlobal('fetch', fetchMock);

    render(<App />);
    fireEvent.change(screen.getByLabelText(/Password/i), { target: { value: 'admin123!' } });
    fireEvent.click(screen.getByRole('button', { name: /Sign In/i }));

    await waitFor(() => {
      expect(screen.getByText('shop-service')).toBeInTheDocument();
    });
    expect(localStorage.getItem('devforge_session')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: /Metrics & Benchmarks/i }));
    await waitFor(() => {
      expect(screen.getByText('100%')).toBeInTheDocument();
    });
  });

  it('clears expired cookie session on 401 response and returns to login', async () => {
    const fetchMock = vi.fn(async (url: string) => {
      if (url.endsWith('/auth/session')) {
        return new Response(JSON.stringify({ username: 'admin', role: 'ADMIN' }), { status: 200 });
      }
      return new Response(JSON.stringify({ error: 'Unauthorized' }), { status: 401 });
    });
    vi.stubGlobal('fetch', fetchMock);

    render(<App />);
    await waitFor(() => {
      expect(screen.getByText(/Session expired/i)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Sign In/i })).toBeInTheDocument();
    });
  });
});
