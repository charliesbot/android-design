import json
from pathlib import Path
import runpy
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

import calibrate
import report
import run

HERE = Path(__file__).resolve().parent


class ArtifactCliTests(unittest.TestCase):
    def test_promotion_rejects_pending_judgments(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / 'results.json').write_text(json.dumps({'cases':[{'name':'music','surface':'phone','status':'pending','checks':{'C-valid':{'pass':True}},'judge':{'R-one':{'pass':None}}}]}))
            result = subprocess.run([sys.executable, str(HERE / 'promote.py'), str(directory)], capture_output=True, text=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn('incomplete', result.stderr)

    def test_scoring_without_launching_backend(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            directory = out / 'music'
            (directory / 'renders').mkdir(parents=True)
            (directory / 'renders/plates-compact-light.png').write_bytes(b'fixture')
            case = {'name':'music','surface':'phone','assertions':[{'id':'R-one','type':'rubric'}]}
            request = run.make_request(case, directory, 'test rubric')
            (directory / 'judge-request.json').write_text(json.dumps(request))
            ballot = {'request_id':request['request_id'],'items':[{'id':'R-one','pass':True,'reason':'Test fixture verdict'}]}
            (directory / 'judge-ballot.json').write_text(json.dumps(ballot))
            (out / 'manifest.json').write_text(json.dumps({'version':1,'cases':[case]}))
            result = {'name':'music','surface':'phone','status':'pending','request_id':request['request_id'],
                      'checks':{'C-valid':{'pass':True}},'judge':{'R-one':{'pass':None}},
                      'renders':[{'screen':'plates','view':'compact','brightness':b,'png':f'plates-compact-{b}.png','pass':True} for b in ('light','dark')],
                      'agent':{'cost':None,'message':'fixture'},'minutes':0}
            (out / 'results.json').write_text(json.dumps({'cases':[result]}))
            with patch.object(sys, 'argv', ['run.py','score','--out',str(out),'--judge-label','test fixture','--no-open']), patch('backends.execute') as backend:
                self.assertEqual(run.main(), 0)
                backend.assert_not_called()
            self.assertEqual(json.loads((out/'results.json').read_text())['cases'][0]['status'], 'passed')

    def test_calibration_requests_bind_every_fixture_including_jpegs(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'calibration'
            with patch.object(sys, 'argv', ['calibrate.py', 'prepare', '--out', str(out)]):
                self.assertEqual(calibrate.main(), 0)
            labels = json.loads((out / 'labels.json').read_text())
            source = json.loads((Path(calibrate.HERE) / 'calibration/labels.json').read_text())['images']
            self.assertEqual(len(labels), len(source))
            jpeg_directory = None
            for index, label in enumerate(labels):
                directory = out / str(index)
                request = json.loads((directory / 'judge-request.json').read_text())
                names = calibrate.label_images(label)
                images = sorted(directory / 'renders' / Path(name).name for name in names)
                self.assertEqual(request['images'], [str(i.resolve()) for i in images])
                for image in images:
                    self.assertIn(str(image.relative_to(directory)), request['artifacts'])
                if label.get('source'):
                    code = (Path(calibrate.HERE) / 'calibration' / label['source']).read_text()
                    self.assertIn(code, request['prompt'])
                    self.assertIn('design/proposal.explore.kt', request['artifacts'])
                else:
                    self.assertNotIn('## Proposal source', request['prompt'])
                image = images[0]
                ballot = {'request_id': request['request_id'], 'items': [
                    {'id': item, 'pass': True, 'reason': 'Fixture verdict'}
                    for item in request['item_ids']]}
                (directory / 'judge-ballot.json').write_text(json.dumps(ballot))
                run.import_ballot(directory)
                if image.suffix == '.jpg':
                    jpeg_directory = directory
            self.assertIsNotNone(jpeg_directory)
            image = next((jpeg_directory / 'renders').glob('*.jpg'))
            image.write_bytes(image.read_bytes() + b'changed')
            with self.assertRaisesRegex(ValueError, 'artifacts changed'):
                run.import_ballot(jpeg_directory)

    def test_report_labels_each_render_with_its_screen_and_view_and_leads_with_compact_light(self):
        renders = [{'screen': 'plates', 'view': 'compact', 'brightness': 'dark', 'png': 'plates-compact-dark.png', 'pass': True},
                   {'screen': 'plates', 'view': 'large', 'brightness': 'light', 'png': 'plates-large-light.png', 'pass': False},
                   {'screen': 'plates', 'view': 'compact', 'brightness': 'light', 'png': 'plates-compact-light.png', 'pass': True}]
        result = {'name': 'music', 'surface': 'phone', 'status': 'failed', 'minutes': 0, 'renders': renders,
                  'checks': {'C-valid': {'pass': True}}, 'judge': {'R-one': {'pass': True}},
                  'agent': {'cost': None, 'message': 'fixture'}}
        with tempfile.TemporaryDirectory() as tmp:
            page = report.write_report(Path(tmp), [result], Path(tmp) / 'baseline').read_text()
        self.assertLess(page.index('music/renders/plates-compact-light.png'), page.index('music/renders/plates-compact-dark.png'))
        self.assertIn('plates/large/light (fails checks)', page)
        self.assertIn('<figcaption>plates/compact/dark</figcaption>', page)

    def test_a_wear_report_leads_with_the_small_watch(self):
        renders = [{'screen': 'main', 'view': 'watch-large', 'brightness': 'dark', 'png': 'main-watch-large-dark.png', 'pass': True},
                   {'screen': 'main', 'view': 'watch', 'brightness': 'dark', 'png': 'main-watch-dark.png', 'pass': True}]
        self.assertEqual(report.primary_first(renders, 'wear')[0]['view'], 'watch')

    def test_promotion_copies_the_primary_render(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / 'music/renders').mkdir(parents=True)
            (directory / 'music/renders/plates-compact-light.png').write_bytes(b'png')
            case = {'name': 'music', 'surface': 'phone', 'status': 'passed', 'checks': {}, 'judge': {'R-one': {'pass': True}},
                    'renders': [{'screen': 'plates', 'view': 'compact', 'brightness': 'dark', 'png': 'plates-compact-dark.png'},
                                {'screen': 'plates', 'view': 'compact', 'brightness': 'light', 'png': 'plates-compact-light.png'}]}
            (directory / 'results.json').write_text(json.dumps({'cases': [case]}))
            with patch('subprocess.run') as sips:
                with patch.object(sys, 'argv', ['promote.py', str(directory)]):
                    runpy.run_path(str(HERE / 'promote.py'), run_name='__main__')
            command = sips.call_args.args[0]
            self.assertTrue(command[-3].endswith('music/renders/plates-compact-light.png'), command)

    def test_pending_is_visible_in_report(self):
        self.assertIn('Pending:', report.failures({'R-one':{'pass':None,'reason':'not graded'}}))
        self.assertEqual(report.score({'R-one':{'pass':None}}), (0,1))
