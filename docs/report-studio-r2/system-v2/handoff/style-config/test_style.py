import copy
import json
import unittest
from pathlib import Path
from validate_style import validate

DEFAULTS = json.loads(Path(__file__).with_name('style-config-v1.defaults.json').read_text(encoding='utf-8'))

class StyleTest(unittest.TestCase):
    def setUp(self):
        self.config = copy.deepcopy(DEFAULTS)

    def test_defaults_valid_and_do_not_contain_assets(self):
        self.assertEqual(validate(self.config), [])
        self.assertNotIn('logoData', self.config)
        self.assertNotIn('orgName', self.config)

    def test_unknown_fields_missing_fields_version_and_types_rejected(self):
        for mutate in (lambda c:c.update(hideWarnings=True), lambda c:c.pop('density'),
                       lambda c:c.update(version='0.1'), lambda c:c.update(economic='false'),
                       lambda c:c.update(accent='url(https://example.com)'),
                       lambda c:c.update(logoData='data:image/png;base64,abc')):
            c=copy.deepcopy(self.config); mutate(c); self.assertTrue(validate(c))

    def test_orders_need_catalog_and_must_be_exact_optional_permutation(self):
        self.config['orders']=[{'family':'monthly','kind':'column','group':'main','keys':['b','a']}]
        self.assertTrue(validate(self.config))
        catalog={('monthly','column','main'):['a','b']}
        self.assertEqual(validate(self.config,catalog),[])
        self.config['orders'][0]['keys']=['a','requiredContext']
        self.assertTrue(validate(self.config,catalog))
        self.config['orders'][0]['keys']=['a','a']
        self.assertTrue(validate(self.config,catalog))

    def test_duplicate_group_rejected(self):
        entry={'family':'weekly','kind':'section','group':'optional','keys':['a']}
        self.config['orders']=[entry,copy.deepcopy(entry)]
        self.assertTrue(validate(self.config,{('weekly','section','optional'):['a']}))

    def test_limit_and_invalid_family_rejected(self):
        self.config['orders']=[{'family':'unknown','kind':'section','group':'x','keys':['a']}]
        self.assertTrue(validate(self.config,{}))
        self.config['orders']=[{'family':'weekly','kind':'section','group':'x','keys':['a']}]*101
        self.assertTrue(validate(self.config,{}))

if __name__=='__main__':
    unittest.main()
