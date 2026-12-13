"""Strict handoff prototype, not a production or authorization boundary."""
import json
import sys
from pathlib import Path
from jsonschema import Draft202012Validator

SCHEMA_PATH = Path(__file__).with_name('style-config-v1.schema.json')
SCHEMA = json.loads(SCHEMA_PATH.read_text(encoding='utf-8'))
Draft202012Validator.check_schema(SCHEMA)
VALIDATOR = Draft202012Validator(SCHEMA)


def validate(config, optional_groups=None):
    """Return error strings. Orders require an authoritative eligibility catalog.

    optional_groups maps (family, kind, group) to the exact optional ID sequence.
    It must come from the trusted report catalog, never from the style itself.
    """
    errors = [f"{'.'.join(str(p) for p in e.absolute_path) or '$'}: {e.message}"
              for e in sorted(VALIDATOR.iter_errors(config), key=lambda e: list(map(str,e.absolute_path)))]
    if errors:
        return errors
    seen = set()
    for i, order in enumerate(config['orders']):
        key = (order['family'], order['kind'], order['group'])
        if key in seen:
            errors.append(f'orders.{i}: duplicate group')
        seen.add(key)
        if optional_groups is None or key not in optional_groups:
            errors.append(f'orders.{i}: optional group not authorized by catalog')
            continue
        expected = optional_groups[key]
        if not isinstance(expected, (list, tuple)) or any(not isinstance(x, str) or not x for x in expected) or len(set(expected)) != len(expected):
            errors.append(f'orders.{i}: invalid catalog group')
        elif len(order['keys']) != len(expected) or set(order['keys']) != set(expected):
            errors.append(f'orders.{i}: keys must be an exact permutation of optional catalog members')
    return errors


def _unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError('duplicate JSON key: ' + key)
        result[key] = value
    return result


def main():
    if len(sys.argv) != 2:
        print('usage: python3 validate_style.py style-config.json', file=sys.stderr)
        return 2
    try:
        config = json.loads(Path(sys.argv[1]).read_text(encoding='utf-8'), object_pairs_hook=_unique_object)
        errors = validate(config)
    except (OSError, ValueError) as e:
        print(str(e), file=sys.stderr)
        return 2
    if errors:
        print('\n'.join(errors), file=sys.stderr)
        return 1
    print('VALID: schema and order checks passed; authorization and renderer are not checked')
    return 0


if __name__ == '__main__':
    sys.exit(main())
