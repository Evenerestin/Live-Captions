/** Nearest-rank percentile, or undefined without samples. */
export function percentile(values: readonly number[], p: number): number | undefined {
	const sorted = [...values].sort((a, b) => a - b);
	return sorted[Math.max(0, Math.ceil((p / 100) * sorted.length) - 1)];
}

export function summary(values: readonly number[]): string {
	const p50 = percentile(values, 50);
	const p95 = percentile(values, 95);
	if (p50 === undefined || p95 === undefined) return "no data yet";
	return `p50 ${(p50 / 1000).toFixed(1)} s, p95 ${(p95 / 1000).toFixed(1)} s (${values.length})`;
}
