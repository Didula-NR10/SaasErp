"""Pure conservative calculation shared by Linux orchestration and local regression checks."""
RESERVE = 512 * 1024**2


def assess(samples, reports, pg_limit, require_container_limit=True):
    reasons = []
    for count in ('1', '25'):
        row = reports[count]
        if row.get('samples') != '1000' or row.get('users') != '100' or row.get('scheduled_throughput') != '100.0':
            reasons.append('Incomplete representative workload: ' + count)
        if row.get('successful_writes') != row.get('observed_writes') or int(row.get('successful_writes', '0')) <= 0 or row.get('leakage_or_corruption') != '0' or row.get('deadlocks') != '0':
            reasons.append('Reconciliation/isolation failed: ' + count)
    low = [s for s in samples if s['phase'] == 'active' and s['companies'] == 1 and s['tenant_backends'] == 2]
    high = [s for s in samples if s['phase'] == 'active' and s['companies'] == 25 and s['tenant_backends'] >= 20]
    if len(low) < 2 or len(high) < 2:
        raise ValueError('Insufficient correlated backend-count plateaus')
    if int(reports['25'].get('peak_physical', '0')) != 24:
        reasons.append('Current 24-reservation ceiling was not reached')
    baseline = samples[0]['postgres']['cgroup_current']
    low_peak = max(s['postgres']['cgroup_current'] for s in low)
    # Integer ceiling avoids rounding headroom in favor of PASS.
    slope = max(max(0, (s['postgres']['cgroup_current']-baseline+s['tenant_backends']-1)//s['tenant_backends'],
                    (s['postgres']['cgroup_current']-low_peak+s['tenant_backends']-3)//(s['tenant_backends']-2)) for s in high)
    if slope <= 0:
        reasons.append('Incremental cgroup growth not measurable')
    per_backend = max(4*1024**2, 2*slope)
    additional = max(33, 71-min(s['tenant_backends'] for s in high))
    projected = additional*per_backend
    available = min(s['available_bytes'] for s in samples)
    if available < projected+RESERVE:
        reasons.append('Insufficient headroom for full 71-slot application budget and 512 MiB reserve')
    peak = max(s['postgres']['cgroup_current'] for s in samples)
    if (require_container_limit and not pg_limit) or (pg_limit and pg_limit-peak < projected+RESERVE):
        reasons.append('PostgreSQL container cannot retain 512 MiB after projected growth')
    for s in samples:
        if s['postgres']['swap_current'] > samples[0]['postgres']['swap_current']:
            reasons.append('PostgreSQL swap grew')
        if s['postgres']['event_oom'] or s['postgres']['event_oom_kill']:
            reasons.append('PostgreSQL OOM event recorded')
    return dict(reasons=sorted(set(reasons)), per_backend_bound_bytes=per_backend,
                projected_additional_bytes=projected, projected_additional_backends=additional,
                reserve_bytes=RESERVE, minimum_available_bytes=available,
                postgres_limit_bytes=pg_limit, postgres_peak_bytes=peak,
                required_host_available_bytes=projected+RESERVE,
                required_postgres_limit_bytes=peak+projected+RESERVE,
                required_additional_ram_bytes=max(0,projected+RESERVE-available))


def classify_failure(reasons, execution_failure=False, configuration_failure=False, safety_failure=False):
    """Keep measured safety failures distinct from missing telemetry or wrong configuration."""
    if not reasons:
        return 'none'
    if execution_failure:
        return 'execution_or_measurement'
    if configuration_failure or any('maintenance slots' in reason for reason in reasons):
        return 'configuration'
    if safety_failure or all(('headroom' in reason or 'container cannot retain' in reason
                             or 'swap grew' in reason or 'OOM' in reason) for reason in reasons):
        return 'memory_safety'
    return 'measurement_or_workload'
