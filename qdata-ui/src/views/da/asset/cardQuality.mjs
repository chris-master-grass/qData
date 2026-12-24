// D3 returns the latest execution for this asset. A missing report has no score.
export function qualityBadge(assetId, report, td) {
  const unavailable = { text: td('da.asset.scoreUnavailable', '评分不可用') };
  if (report == null) return { text: td('da.asset.unrated', '未评测') };
  if (String(report.assetId) !== String(assetId)) return unavailable;
  if (report.logId == null) return { text: td('da.asset.unrated', '未评测') };

  const detail = [td('da.asset.qualityScoreTooltip'), '#' + report.logId, report.lastExecuteTime]
    .filter(Boolean).join(' · ');
  switch (String(report.successFlag)) {
    case '1':
      return { text: td('da.asset.evaluationFailed', '评测失败'), detail };
    case '2':
      return { text: td('da.asset.evaluating', '评测中'), detail };
    case '0': {
      const value = report.score;
      if (value == null || value === '') return { text: td('da.asset.noScore', '暂无评分'), detail };
      if (!/^\d+(\.\d+)?$/.test(String(value)) || Number(value) > 100) return unavailable;
      return { text: Number(value).toFixed(2) + td('da.asset.scoreUnit'), detail };
    }
    default:
      return unavailable;
  }
}

// Limit requests to the displayed page. Late responses cannot update a newer page.
export async function loadCardQuality(rows, fetchReport, isCurrent, badges, td) {
  const ids = [...new Set(rows.map(row => row.id))];
  let next = 0;
  async function worker() {
    while (isCurrent() && next < ids.length) {
      const assetId = ids[next++];
      let badge;
      try {
        const response = await fetchReport({ assetId });
        if (response.code !== 200) throw new Error('Quality report request failed');
        badge = qualityBadge(assetId, response.data, td);
      } catch {
        badge = { text: td('da.asset.scoreUnavailable', '评分不可用') };
      }
      if (isCurrent()) badges[assetId] = badge;
    }
  }
  await Promise.all(Array.from({ length: Math.min(3, ids.length) }, worker));
}
