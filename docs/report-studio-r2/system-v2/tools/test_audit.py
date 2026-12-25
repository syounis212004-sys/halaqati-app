import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('pdf_audit', Path(__file__).with_name('audit.py'))
audit = importlib.util.module_from_spec(spec)
spec.loader.exec_module(audit)

class AuditExitTests(unittest.TestCase):
 def valid(self):
  return {'file':'ok.pdf','pages':1,'cairo_embedded':True,'nonempty_text_pages':1,'footer_sequences':1,'out_of_page_words':[],'sparse_body_pages':[]}
 def test_valid_expected_file_succeeds(self):
  self.assertEqual(audit.failure_count([self.valid()],{'ok.pdf'}),0)
 def test_missing_file_and_each_reported_failure_fail(self):
  self.assertGreater(audit.failure_count([] ,{'ok.pdf'}),0)
  for field,value in [('error','broken'),('cairo_embedded',False),('nonempty_text_pages',0),('footer_sequences',0),('out_of_page_words',[{}]),('sparse_body_pages',[{}])]:
   case=self.valid();case[field]=value
   with self.subTest(field=field):self.assertGreater(audit.failure_count([case],{'ok.pdf'}),0)
 def test_wrong_file_name_fails_even_if_count_matches(self):
  self.assertGreater(audit.failure_count([self.valid()],{'required.pdf'}),0)

if __name__ == '__main__':unittest.main()
