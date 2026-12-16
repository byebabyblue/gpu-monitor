"""Stable, bounded 24-hour GPU history shared by the collector and API."""
from bisect import bisect_left
import math
from operator import itemgetter

RANGE_BUCKET_SECONDS = {15: 2, 60: 5, 360: 30, 1440: 120}
_timestamp = itemgetter('t')


def _aggregate(samples, width):
    # append_sample maintains chronological order. Build each bucket once,
    # without allocating a throwaway dictionary for every additional sample.
    result = []
    last_key = None
    for point in samples:
        key = math.floor(point['t'] / width)
        if key != last_key:
            bucket = {'v': 0., 'n': 0, '_width': width, 'memory': 0., 'memory_n': 0}
            result.append(bucket)
            last_key = key
        count = point.get('n', 1)
        bucket['v'] += point['v'] * count
        bucket['n'] += count
        bucket['t'] = point['t']
        if point.get('memory') is not None:
            memory_count = point.get('memory_n', count)
            bucket['memory'] += point['memory'] * memory_count
            bucket['memory_n'] += memory_count
    for bucket in result:
        bucket['v'] /= bucket['n']
        bucket['memory'] = (bucket['memory'] / bucket['memory_n']
                            if bucket['memory_n'] else None)
    return result


def _compact_before(history, cutoff, width):
    # Cutoffs always land on bucket boundaries. Only the suffix newly crossing
    # this boundary needs merging, including after a gap in collection.
    end = bisect_left(history, cutoff, key=_timestamp)
    start = end
    while start and history[start - 1].get('_width', 0) < width:
        start -= 1
    if start < end:
        history[start:end] = _aggregate(history[start:end], width)


def append_sample(history, timestamp, utilization, memory=None):
    """Append in timestamp order. Never modify a point held by an older snapshot."""
    if history and timestamp <= history[-1]['t']:
        return  # Clock corrections must not reorder or overwrite recorded samples.
    history.append({'t': timestamp, 'v': utilization, 'memory': memory})
    cutoff = timestamp - 86400
    if history[0]['t'] < cutoff:
        del history[:bisect_left(history, cutoff, key=_timestamp)]
    if len(history) < 2 or timestamp // 30 == history[-2]['t'] // 30:
        return
    # Match the precision of EVERY visible range. A five-second 1h bucket
    # must never be replaced by a minute average while it is still visible.
    raw_start = math.floor((timestamp - 3600) / 30) * 30
    medium_start = math.floor((timestamp - 21600) / 120) * 120
    _compact_before(history, medium_start, 120)
    _compact_before(history, raw_start, 30)


def history_points(history, range_minutes=1440):
    """Read an ordered snapshot without copying or scanning out-of-range points."""
    width = RANGE_BUCKET_SECONDS[range_minutes]
    if not history:
        return []
    cutoff = history[-1]['t'] - range_minutes * 60
    start = bisect_left(history, cutoff, key=_timestamp)
    # Bucket boundaries are anchored to the epoch, never to the sample count
    # or the moving start of the chart. Completed buckets cannot change.
    return [{'timestamp': p['t'], 'value': p['v'], 'memory_percent': p['memory']}
            for p in _aggregate(history[start:] if start else history, width)]
