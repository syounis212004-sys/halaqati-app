"""Fail CI on missing, failed, skipped, or incomplete adb instrumentation runs."""
import re
import sys
from pathlib import Path


def verify(output: str, expected: int) -> int:
    status = [int(code) for code in re.findall(r'^INSTRUMENTATION_STATUS_CODE:\s*(-?\d+)$', output, re.M)]
    result = re.findall(r'^INSTRUMENTATION_CODE:\s*(-?\d+)$', output, re.M)
    summary = re.findall(r'^OK \((\d+) tests?\)$', output, re.M)
    if (expected < 1 or result != ['-1'] or len(summary) != 1 or
            any(code not in (0, 1) for code in status) or
            'INSTRUMENTATION_FAILED:' in output or 'FAILURES!!!' in output):
        raise ValueError('Instrumentation failed, skipped tests, or did not produce a complete result')
    count = int(summary[0])
    if count != expected or status.count(0) != count or status.count(1) != count:
        raise ValueError(f'Expected {expected} fully executed tests, got {count}')
    return count


if __name__ == '__main__':
    try:
        count = verify(Path(sys.argv[1]).read_text(), int(sys.argv[2]))
    except ValueError as exc:
        sys.exit(str(exc))
    print(f'Verified {count} device tests passed')
