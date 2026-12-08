import json
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import judge
import report
import run

BINARY = '/Apps/AndroidDesignPreview'
SRC_DIR = '/Apps/app'
BOOTSTRAP_DIR = '/Apps/app/host/build/bootstrap'
SERVER_CP = '/Apps/app/host/build/bootstrap/server.cp'
VIEWS = (('compact', 'light'), ('compact', 'dark'), ('medium', 'light'), ('expanded', 'light'), ('large', 'light'))


def _view_pair(item):
    if isinstance(item, tuple):
        return item
    return (item, 'dark' if item.startswith('watch') else 'light')


def fake_case(directory):
    """A case directory shaped like prepare() leaves it, without running git."""
    design = directory / 'design'
    design.mkdir(parents=True)
    proposal = design / 'proposal.explore.kt'
    proposal.write_text('val preview = designBoard { screen("main") {} }\n')
    (directory / 'case.json').write_text(json.dumps({'proposal': str(proposal), 'title': 'music'}))
    return proposal


def write_report(directory, screens=('plates',), views=VIEWS, *, valid=True, failing=(), ends=(), overlays=()):
    """What the app's `render` leaves in <case>/renders/: a PNG and a tree per screen and view, and report.json.

    `overlays` are screens named `screen+overlay`, listed like any other. `ends` are the screens whose entries
    also list a list-scrolled-to-its-end PNG and tree (`endPng`, `endTree`). Returns the PNG paths on disk.
    """
    out = directory / 'renders'
    out.mkdir(exist_ok=True)
    entries = []
    for screen in (*screens, *overlays):
        for item in views:
            view, brightness = _view_pair(item)
            (out / f'{screen}-{view}-{brightness}.png').write_bytes(b'png')
            (out / f'{screen}-{view}-{brightness}.tree.json').write_text('{}')
            bad = (screen, view) in failing or (screen, view, brightness) in failing
            entry = {'screen': screen, 'view': view, 'brightness': brightness,
                     'png': f'{screen}-{view}-{brightness}.png',
                     'tree': f'{screen}-{view}-{brightness}.tree.json', 'pass': not bad,
                     'failures': ['touch-target: open 40x40'] if bad else []}
            if screen in ends:
                (out / f'{screen}-{view}-{brightness}-end.png').write_bytes(b'end')
                (out / f'{screen}-{view}-{brightness}-end.tree.json').write_text('{}')
                entry |= {'endPng': f'{screen}-{view}-{brightness}-end.png',
                          'endTree': f'{screen}-{view}-{brightness}-end.tree.json'}
            entries.append(entry)
    report = {'proposal': 'p', 'design': None, 'theme': {'seed': '#B5523B', 'variant': 'tonal-spot', 'contrast': 0.0},
              'valid': valid, 'errors': [], 'renders': entries, 'pass': valid and not failing}
    (out / 'report.json').write_text(json.dumps(report))
    return [str(p.resolve()) for p in sorted(out.glob('*.png'))]


def fake_render(directory, **kwargs):
    def fake_render_fn(case_dir, **render_kwargs):
        images = write_report(directory, **kwargs)
        return images, None
    return fake_render_fn


class PrepareTest(unittest.TestCase):
    def test_prepare_builds_a_fixture_repo_with_design_assets_and_no_starter(self):
        case = next(iter(run.select_cases('music')))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp) / 'music'
            proposal = run.prepare(case, directory)
            log = subprocess.run(['git', 'log', '--oneline'], cwd=directory, capture_output=True, text=True)
            self.assertEqual(log.returncode, 0)
            self.assertEqual(len(log.stdout.strip().splitlines()), 1)
            self.assertTrue((directory / 'skills/android-design/SKILL.md').is_file())
            self.assertTrue((directory / 'skills/android-design-explore/SKILL.md').is_file())
            self.assertEqual(proposal, directory / 'design/proposal.explore.kt')
            self.assertTrue((directory / 'design/assets/album_art.jpg').is_file())
            self.assertEqual(sorted(p.name for p in (directory / 'design').iterdir()), ['assets'])
            self.assertFalse((directory / 'DESIGN.md').exists())
            self.assertFalse(proposal.exists())
            info = json.loads((directory / 'case.json').read_text())
            self.assertEqual(info, {'proposal': str(proposal), 'title': 'music'})
            self.assertEqual(run.proposal_path(directory), proposal)

    def test_prompt_names_the_proposal_the_design_file_and_both_skill_copies(self):
        case = next(iter(run.select_cases('music')))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp) / 'music'
            proposal = run.prepare(case, directory)
            text = run.prompt_for(case, directory)
            self.assertIn(str(proposal), text)
            self.assertIn(str(directory / 'DESIGN.md'), text)
            self.assertIn(str(directory / 'skills/android-design'), text)
            self.assertIn(str(directory / 'skills/android-design-explore'), text)
            self.assertIn('android-design-preview check', text)
            self.assertIn(case['prompt'], text)
            self.assertNotIn('{{', text)

    def test_evals_json_has_no_compose_wording_or_parked_cases(self):
        cases = json.loads((run.HERE / 'evals.json').read_text())['evals']
        self.assertEqual([c['name'] for c in cases], ['music', 'finance', 'settings', 'trek', 'recipes', 'mail', 'workout', 'player', 'reminder'])
        for case in cases:
            self.assertNotRegex(case['prompt'], r'R\.drawable|Compose|Kotlin|EvalScreen')
            ids = [a['id'] for a in case['assertions']]
            codes = [a['id'] for a in case['assertions'] if a['type'] == 'code']
            if case['surface'] == 'phone':
                self.assertIn('1280x800', case['prompt'])
                self.assertEqual(codes, ['C-valid', 'C-review', 'C-palette'])
                self.assertIn('R-adaptive', ids)
            for target in (f['to'] for f in case['files']):
                self.assertIn(target, case['prompt'])

    def test_wear_cases_use_the_wear_checks_and_items_and_no_phone_only_ones(self):
        cases = [c for c in json.loads((run.HERE / 'evals.json').read_text())['evals'] if c['surface'] == 'wear']
        self.assertEqual([c['name'] for c in cases], ['workout', 'player', 'reminder'])
        rubric = (run.HERE / 'rubric.md').read_text()
        phone_only = {'R-fill', 'R-surfaces', 'R-font', 'R-platform', 'R-dark', 'R-adaptive', 'R-idea'}
        wear = {'R-wear-round', 'R-wear-glance', 'R-wear-hero', 'R-wear-sizes', 'R-wear-color'}
        for case in cases:
            ids = [a['id'] for a in case['assertions']]
            self.assertEqual([a['id'] for a in case['assertions'] if a['type'] == 'code'], ['C-valid', 'C-review'])
            self.assertTrue({'R-hierarchy', 'R-controls', 'R-text'} | wear <= set(ids), case['name'])
            self.assertFalse(phone_only & set(ids), case['name'])
            own = [i for i in ids if i.startswith(f"R-{case['name']}-")]
            self.assertTrue(own, case['name'])
            self.assertIn('204x204', case['prompt'])
            self.assertIn('227x227', case['prompt'])
            self.assertEqual(case['files'], [])
            for key in ids:
                if key.startswith('R-') and key not in own:
                    self.assertIn(f'**{key}:**', rubric)

    def test_wear_prompt_targets_the_watches_and_leaves_no_phone_views(self):
        for case in run.select_cases('workout,music'):
            with tempfile.TemporaryDirectory() as tmp:
                directory = Path(tmp) / case['name']
                run.prepare(case, directory)
                text = run.prompt_for(case, directory)
            self.assertNotIn('{{', text)
            if case['surface'] == 'wear':
                self.assertIn('design/proposal-wear.explore.kt', text)
                self.assertIn('compose-signatures-wear.md', text)
                self.assertIn('204x204', text)
                self.assertIn('227x227', text)
                self.assertIn('both watch views', text)
                for phone in ('411x923', '1280x800', 'medium', 'five targets', 'compose-signatures.md'):
                    self.assertNotIn(phone, text)
            else:
                self.assertIn('design/proposal.explore.kt', text)
                self.assertIn('compose-signatures.md', text)
                self.assertIn('411x923', text)
                self.assertIn('all five targets', text)
                self.assertNotIn('227x227', text)
                self.assertNotIn('compose-signatures-wear.md', text)

    def test_a_wear_case_is_checked_without_the_palette_check_and_judged_with_its_own_items(self):
        case = next(iter(run.select_cases('workout')))
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            directory = out / 'workout'
            fake_case(directory)
            (out / 'rubric.md').write_text('Rubric')
            with mock.patch.object(run, 'render', fake_render(directory, screens=('main',), views=('watch', 'watch-large'))):
                result = run.evaluate_case(case, out)
            self.assertEqual(set(result['checks']), {'C-valid', 'C-review'})
            self.assertEqual(result['surface'], 'wear')
            self.assertEqual(set(result['judge']), {a['id'] for a in case['assertions'] if a['type'] == 'rubric'})
            self.assertIn('R-wear-round', result['judge'])
            self.assertNotIn('R-adaptive', result['judge'])
            request = json.loads((directory / 'judge-request.json').read_text())
            self.assertIn('main/watch-large', request['prompt'])
            self.assertEqual(result['status'], 'pending')

    def test_code_calibration_labels_have_sources_and_cover_every_code_item(self):
        labels = json.loads((run.HERE / 'calibration/labels.json').read_text())['images']
        coded = [label for label in labels if label.get('source')]
        cases = {c['name']: c for c in json.loads((run.HERE / 'evals.json').read_text())['evals']}
        for label in coded:
            self.assertTrue((run.HERE / 'calibration' / label['source']).is_file(), label['source'])
            self.assertTrue((run.HERE / 'calibration' / label['image']).is_file(), label['image'])
            ids = {a['id'] for a in cases[label['case']]['assertions']}
            self.assertLessEqual(set(label['expect']), ids, label['source'])
        for item in judge.CODE_ITEMS:
            verdicts = {label['expect'][item] for label in coded if item in label['expect']}
            self.assertEqual(verdicts, {True, False}, f'{item} needs a passing and a failing fixture')

    def test_every_phone_case_judges_the_code_items_and_no_wear_case_does(self):
        for case in json.loads((run.HERE / 'evals.json').read_text())['evals']:
            ids = {a['id'] for a in case['assertions'] if a['type'] == 'rubric'}
            if case['surface'] == 'phone':
                self.assertLessEqual(set(judge.CODE_ITEMS), ids, case['name'])
            else:
                self.assertFalse(set(judge.CODE_ITEMS) & ids, case['name'])

    def test_the_judge_request_carries_the_proposal_source(self):
        case = next(iter(run.select_cases('settings')))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            proposal = fake_case(directory)
            write_report(directory)
            request = run.make_request(case, directory, (run.HERE / 'rubric.md').read_text())
            self.assertIn('## Proposal source', request['prompt'])
            self.assertIn(proposal.read_text(), request['prompt'])
            self.assertLess(request['prompt'].index('## Proposal source'), request['prompt'].index('## Items to answer'))
            self.assertIn('R-semantics', request['item_ids'])

    def test_a_request_without_code_items_leaves_the_source_out(self):
        case = next(iter(run.select_cases('workout')))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            proposal = fake_case(directory)
            write_report(directory, views=('watch', 'watch-large'))
            request = run.make_request(case, directory, (run.HERE / 'rubric.md').read_text())
            self.assertNotIn('## Proposal source', request['prompt'])
            self.assertNotIn(proposal.read_text(), request['prompt'])
            self.assertIn('design/proposal.explore.kt', request['artifacts'])

    def test_wear_calibration_labels_match_their_sources_and_cases(self):
        src = run.HERE / 'calibration/wear-src'
        labels = json.loads((run.HERE / 'calibration/labels.json').read_text())['images']
        planned = [label for label in labels if label.get('images', [''])[0].startswith('wear-')]
        cases = {c['name']: c for c in json.loads((run.HERE / 'evals.json').read_text())['evals']}
        catalog = 'https://github.com/charliesbot/android-design/catalogs/wear-m3-expressive/v1'
        for label in planned:
            name = label['images'][0].removeprefix('wear-').removesuffix('-watch.png')
            proposal = json.loads((src / f'{name}.proposal.json').read_text())
            self.assertTrue(all(s['catalogId'] == catalog for s in proposal['screens'].values()), name)
            ids = {a['id'] for a in cases[label['case']]['assertions']}
            self.assertLessEqual(set(label['expect']), ids, name)
            self.assertTrue(all((run.HERE / 'calibration' / image).is_file() for image in label['images']), name)
        self.assertEqual(len(planned), len(list(src.glob('*.proposal.json'))))


class ArtifactPipelineTests(unittest.TestCase):
    def test_prepare_run_never_launches_an_agent_and_refuses_overwrite(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'run'
            case = next(iter(run.select_cases('finance')))
            run.prepare_run([case], out)
            self.assertTrue((out / 'finance/prompt.md').is_file())
            self.assertTrue((out / 'manifest.json').is_file())
            with self.assertRaises(FileExistsError):
                run.prepare_run([case], out)

    def test_render_runs_cli_render_into_the_case_renders(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            proposal = fake_case(directory)
            calls = []

            def fake_subproc(cmd, **kwargs):
                calls.append((cmd, kwargs))
                write_report(directory, screens=('plates', 'detail'))
                return subprocess.CompletedProcess(cmd, 0, '', '')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_subproc):
                images, error = run.render(
                    directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
            self.assertIsNone(error)
            self.assertEqual(calls[0][0][:4], [BINARY, 'render', str(proposal), '--out'])
            self.assertEqual(Path(calls[0][0][4]).resolve(), (directory / 'renders').resolve())
            self.assertEqual(len(images), 10)
            self.assertTrue(all(p.endswith('.png') for p in images))
            self.assertTrue(run.render_complete(run.report_renders(directory)))

    def test_render_passes_the_design_file_the_agent_wrote(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            design = directory / 'DESIGN.md'
            design.write_text('---\nversion: alpha\n---\n')
            calls = []

            def fake_subproc(cmd, **kwargs):
                calls.append(cmd)
                write_report(directory)
                return subprocess.CompletedProcess(cmd, 0, '', '')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_subproc):
                run.render(directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR))
            idx = calls[0].index('--design')
            self.assertEqual(calls[0][idx + 1], str(design))

    def test_render_clears_stale_renders(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            write_report(directory, views=(('compact', 'light'),))
            stale = directory / 'renders/old.png'
            stale.write_bytes(b'old')

            def fake_subproc(cmd, **kwargs):
                write_report(directory, views=(('compact', 'dark'),))
                return subprocess.CompletedProcess(cmd, 0, '', '')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_subproc):
                images, error = run.render(
                    directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
            self.assertIsNone(error)
            self.assertFalse(stale.exists())
            self.assertEqual([Path(p).name for p in images], ['plates-compact-dark.png'])

    def test_an_invalid_proposal_and_failing_findings_are_not_infrastructure_errors(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)

            def fake_invalid(cmd, **kwargs):
                write_report(directory, valid=False, views=())
                return subprocess.CompletedProcess(cmd, 2, '', 'invalid')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_invalid):
                images, error = run.render(
                    directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
            self.assertEqual(images, [])
            self.assertIsNone(error)
            self.assertFalse(run.render_complete(run.report_renders(directory)))

            def fake_findings(cmd, **kwargs):
                write_report(directory, valid=True, failing=(('plates', 'compact', 'light'),))
                return subprocess.CompletedProcess(cmd, 1, '', 'contrast failed')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_findings):
                images, error = run.render(
                    directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
            self.assertEqual(len(images), 5)
            self.assertIsNone(error)

    def test_a_crash_without_a_report_or_exit_3_is_an_infrastructure_error(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)

            def fake_not_ready(cmd, **kwargs):
                return subprocess.CompletedProcess(cmd, 3, '', 'server not ready')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_not_ready):
                images, error = run.render(
                    directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
            self.assertEqual(images, [])
            self.assertIn('without report.json', error)

    def test_a_missing_bootstrap_stops_the_render_with_the_bootstrap_hint(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            hint = RuntimeError('Run `./gradlew :host:exportBootstrap` from app/')
            with mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', side_effect=hint), \
                    self.assertRaisesRegex(RuntimeError, 'exportBootstrap'):
                run.render(directory)

    def test_generation_hands_the_v7_cli_and_bootstrap_context_to_the_agent(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / 'prompt.md').write_text('brief')
            reply = {'message': 'done'}
            with mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', return_value=Path(SERVER_CP)), \
                    mock.patch.object(run, 'stop_preview_server') as stopper, \
                    mock.patch.object(run, 'execute', return_value=reply) as agent:
                run.generate(directory, 'claude', cache_dir=Path(tmp) / 'cache')
            self.assertEqual(agent.call_args.kwargs['mcp_binary'], Path(BINARY))
            self.assertEqual(agent.call_args.kwargs['preview_src'], Path(SRC_DIR))
            self.assertEqual(agent.call_args.kwargs['bootstrap_dir'], Path(BOOTSTRAP_DIR))
            self.assertNotIn('preview_backend', agent.call_args.kwargs)
            self.assertEqual(agent.call_args.kwargs['cache_dir'], Path(tmp) / 'cache')
            self.assertEqual(agent.call_args.kwargs['role'], 'generator')
            stopper.assert_called_once()

    def test_run_main_shares_one_cache_dir_and_starts_and_stops_server_once(self):
        cases = [{'name': 'music', 'surface': 'phone', 'prompt': 'music', 'files': [], 'assertions': [{'type': 'code', 'id': 'C-valid'}, {'type': 'rubric', 'id': 'R-one'}]},
                 {'name': 'settings', 'surface': 'phone', 'prompt': 'settings', 'files': [], 'assertions': [{'type': 'code', 'id': 'C-valid'}, {'type': 'rubric', 'id': 'R-one'}]}]
        gen_calls = []

        def fake_gen(case_dir, backend, model=None, *, cache_dir=None, stop_server=True):
            gen_calls.append((case_dir.name, cache_dir, stop_server))
            return {'wall_seconds': 5.0, 'turns': 1, 'message': 'ok'}

        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'run-out'
            with mock.patch.object(run, 'select_cases', return_value=cases), \
                    mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', return_value=Path(SERVER_CP)), \
                    mock.patch.object(run, '_start_preview_server') as starter, \
                    mock.patch.object(run, 'generate', side_effect=fake_gen), \
                    mock.patch.object(run, 'render', return_value=([], None)), \
                    mock.patch.object(run, 'run_checks', return_value={'C-valid': {'pass': True}}), \
                    mock.patch.object(run, 'stop_preview_server') as stopper, \
                    mock.patch.object(run.sys, 'argv', ['run.py', 'run', '--out', str(out), '--generator', 'agy', '--judge', 'agy', '--parallel', '2', '--no-open']):
                rc = run.main()
        self.assertEqual(rc, 2)
        self.assertEqual(len(gen_calls), 2)
        self.assertTrue(all(stop is False for _, _, stop in gen_calls))
        self.assertEqual(len({c for _, c, _ in gen_calls}), 1)
        starter.assert_called_once()
        stopper.assert_called_once()

    def test_run_main_stops_server_and_cleans_cache_when_start_fails(self):
        cases = [{'name': 'music', 'surface': 'phone', 'prompt': 'music', 'files': [], 'assertions': [{'type': 'code', 'id': 'C-valid'}]}]
        seen_caches = []

        def fake_stop(case_dir, binary, **kwargs):
            seen_caches.append(kwargs.get('cache_dir'))
            return True

        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp) / 'run-out'
            with mock.patch.object(run, 'select_cases', return_value=cases), \
                    mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', return_value=Path(SERVER_CP)), \
                    mock.patch.object(run, '_start_preview_server', side_effect=RuntimeError('start timed out')), \
                    mock.patch.object(run, 'stop_preview_server', side_effect=fake_stop) as stopper, \
                    mock.patch.object(run.sys, 'argv', ['run.py', 'run', '--out', str(out), '--generator', 'agy', '--judge', 'agy', '--no-open']):
                with self.assertRaises(SystemExit) as ctx:
                    run.main()
        self.assertEqual(ctx.exception.code, 1)
        stopper.assert_called_once()
        self.assertEqual(len(seen_caches), 1)
        self.assertIsNotNone(seen_caches[0])
        self.assertFalse(seen_caches[0].exists())

    def test_build_stops_preview_server_after_render_and_on_error(self):
        case = next(iter(run.select_cases('music')))
        with tempfile.TemporaryDirectory() as tmp:
            case_dir = Path(tmp) / 'music'
            with mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', return_value=Path(SERVER_CP)), \
                    mock.patch.object(run, 'generate', return_value={'message': 'ok'}) as gen, \
                    mock.patch.object(run, 'render', return_value=(['/tmp/a.png'], None)) as rend, \
                    mock.patch.object(run, 'stop_preview_server', return_value=True) as stopper:
                run.build(case, case_dir, 'claude')
            self.assertIs(gen.call_args.kwargs['stop_server'], False)
            self.assertEqual(gen.call_args.kwargs['cache_dir'], rend.call_args.kwargs['cache_dir'])
            stopper.assert_called_once()

            case_dir2 = Path(tmp) / 'music-err'
            with mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', return_value=Path(SERVER_CP)), \
                    mock.patch.object(run, 'generate', return_value={'message': 'ok'}), \
                    mock.patch.object(run, 'render', return_value=([], 'render boom')), \
                    mock.patch.object(run, 'stop_preview_server', return_value=True) as stopper2:
                with self.assertRaisesRegex(RuntimeError, 'render boom'):
                    run.build(case, case_dir2, 'claude')
            stopper2.assert_called_once()

    def test_missing_judge_is_pending_not_passed(self):
        case = {'name': 'music', 'surface': 'phone', 'assertions': [{'type': 'rubric', 'id': 'R-one'}]}
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            directory = out / 'music'
            fake_case(directory)
            (out / 'rubric.md').write_text('Rubric')
            images = write_report(directory)
            ok = {'C-valid': {'pass': True}}
            with mock.patch.object(run, 'render', return_value=(images, None)), \
                    mock.patch.object(run, 'run_checks', return_value=ok), mock.patch.object(run, 'judge') as grade:
                result = run.evaluate_case(case, out)
            grade.assert_not_called()
            self.assertEqual(result['status'], 'pending')
            self.assertIsNone(result['judge']['R-one']['pass'])
            self.assertEqual(run.exit_code([result]), 2)
            self.assertEqual(len(result['renders']), 5)
            self.assertEqual(set(result['renders'][0]), {'screen', 'view', 'brightness', 'png', 'pass'})

    def test_failed_check_fails_the_case(self):
        case = {'name': 'music', 'surface': 'phone', 'assertions': [{'type': 'rubric', 'id': 'R-one'}]}
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            directory = out / 'music'
            fake_case(directory)
            (out / 'rubric.md').write_text('Rubric')
            bad = {'C-valid': {'pass': False, 'detail': 'invalid'}}
            with mock.patch.object(run, 'render', return_value=([], None)), mock.patch.object(run, 'run_checks', return_value=bad):
                result = run.evaluate_case(case, out)
            self.assertEqual(result['status'], 'failed')
            self.assertEqual(run.exit_code([result]), 1)
            self.assertEqual(result['renders'], [])

    def test_judge_request_lists_each_render_with_its_screen_and_view(self):
        case = next(iter(run.select_cases('music')))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            images = write_report(directory, screens=('player', 'queue'))
            (directory / 'DESIGN.md').write_text('---\nversion: alpha\n---\n')
            request = run.make_request(case, directory, (run.HERE / 'rubric.md').read_text())
            self.assertEqual(request['images'], sorted(images))
            for screen in ('player', 'queue'):
                for view, brightness in VIEWS:
                    self.assertIn(f'- {screen}/{view}/{brightness}: ', request['prompt'])
            self.assertIn('R-adaptive', request['item_ids'])
            self.assertNotIn('C-valid', request['item_ids'])
            self.assertNotIn('.tree.json', request['prompt'])
            hashed = set(request['artifacts'])
            self.assertIn('design/proposal.explore.kt', hashed)
            self.assertIn('DESIGN.md', hashed)
            self.assertIn('renders/player-large-light.png', hashed)
            self.assertFalse(any(k.endswith('.tree.json') for k in hashed))

    def test_the_judge_gets_the_end_of_a_scrolling_list_and_each_overlay_render(self):
        case = next(iter(run.select_cases('workout')))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            views = ('watch', 'watch-large')
            images = write_report(directory, screens=('list',), views=views, ends=('list',),
                                  overlays=('list+sure',))
            request = run.make_request(case, directory, (run.HERE / 'rubric.md').read_text())
            self.assertEqual(request['images'], sorted(images))
            self.assertEqual(len(images), 6)
            for view in views:
                self.assertIn(f'- list/{view}/dark: ', request['prompt'])
                self.assertIn(f'- list/{view}/dark (end of list): ', request['prompt'])
                self.assertIn(f'- list+sure/{view}/dark: ', request['prompt'])
            self.assertIn('renders/list-watch-dark-end.png', request['artifacts'])
            self.assertFalse(any(k.endswith('.tree.json') for k in request['artifacts']))

    def test_report_renders_lists_the_end_png_as_its_own_entry_after_the_top_one(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            write_report(directory, screens=('list', 'detail'), views=('watch',), ends=('list',))
            found = run.report_renders(directory)
            self.assertEqual([(r['screen'], r['png'], r.get('end')) for r in found],
                             [('list', 'list-watch-dark.png', None), ('list', 'list-watch-dark-end.png', True),
                              ('detail', 'detail-watch-dark.png', None)])
            self.assertTrue(all(Path(r['png_path']).is_file() for r in found))

    def test_a_listed_end_png_that_is_missing_is_skipped(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            write_report(directory, screens=('list',), views=('watch',), ends=('list',))
            (directory / 'renders/list-watch-dark-end.png').unlink()
            self.assertEqual([r['png'] for r in run.report_renders(directory)], ['list-watch-dark.png'])

    def test_a_failing_overlay_render_fails_c_review_by_its_name(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            write_report(directory, screens=('list',), views=('watch',), overlays=('list+sure',),
                         failing=(('list+sure', 'watch'),))
            out = run.run_checks(directory, 'wear')
            self.assertFalse(out['C-review']['pass'])
            self.assertIn('list+sure/watch/dark', out['C-review']['detail'])

    def test_import_refuses_changed_artifacts_and_wrong_request(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            proposal = fake_case(directory)
            (directory / 'renders').mkdir()
            (directory / 'renders/plates-compact-light.png').write_bytes(b'first')
            case = {'name': 'music', 'surface': 'phone', 'assertions': [{'type': 'rubric', 'id': 'R-one'}]}
            request = run.make_request(case, directory, 'Rubric')
            ballot = {'request_id': request['request_id'], 'items': [{'id': 'R-one', 'pass': True, 'reason': 'Clear'}]}
            (directory / 'judge-request.json').write_text(json.dumps(request))
            (directory / 'judge-ballot.json').write_text(json.dumps(ballot))
            self.assertTrue(run.import_ballot(directory)['R-one']['pass'])
            (directory / 'renders/plates-compact-light.png').write_bytes(b'changed')
            with self.assertRaisesRegex(ValueError, 'changed'):
                run.import_ballot(directory)
            (directory / 'renders/plates-compact-light.png').write_bytes(b'first')
            self.assertTrue(run.import_ballot(directory)['R-one']['pass'])
            proposal.write_text('{"format": 2}')
            with self.assertRaisesRegex(ValueError, 'changed'):
                run.import_ballot(directory)
            proposal.write_text('{"format": 1}')
            (directory / 'DESIGN.md').write_text('added after judging')
            with self.assertRaisesRegex(ValueError, 'changed'):
                run.import_ballot(directory)

    def test_artifact_judging_uses_the_same_brief_and_prompt_as_calibration(self):
        case = next(c for c in run.select_cases('finance'))
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            (directory / 'renders').mkdir()
            (directory / 'renders/plates-compact-light.png').write_bytes(b'png')
            rubric = (run.HERE / 'rubric.md').read_text()
            request = run.make_request(case, directory, rubric)
            self.assertIn(case['prompt'], request['prompt'])
            self.assertEqual(request['prompt'], judge.prompt_for(
                case['name'], request['images'], request['item_ids']))

    def test_case_selection_rejects_unknown_names(self):
        with self.assertRaises(ValueError):
            run.select_cases('typo')

    def test_generate_writes_generator_metrics_json_and_evaluate_separates_timings(self):
        case = {'name': 'music', 'surface': 'phone', 'assertions': [{'type': 'rubric', 'id': 'R-one'}]}
        reply = {
            'backend': 'agy',
            'model': 'Gemini 3.8 Flash (High)',
            'wall_seconds': 84.5,
            'turns': 12,
            'input_tokens': 41000,
            'output_tokens': 2200,
            'thinking_tokens': 900,
            'cache_read_tokens': 30000,
            'cache_creation_tokens': None,
            'cost': None,
            'check_calls': 4,
            'compile_retries': 1,
            'skill_bytes_read': 58400,
            'skill_read_calls': 4,
            'skill_unique_files': 3,
            'skill_files_read': {'android-design/SKILL.md': {'reads': 2, 'bytes': 40700}},
            'message': 'done',
        }
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            directory = out / 'music'
            fake_case(directory)
            (directory / 'prompt.md').write_text('brief')
            (out / 'rubric.md').write_text('Rubric')
            images = write_report(directory)
            with mock.patch.object(run, 'app_binary', return_value=Path(BINARY)), \
                    mock.patch.object(run, 'preview_src', return_value=Path(SRC_DIR)), \
                    mock.patch.object(run, 'bootstrap_dir', return_value=Path(BOOTSTRAP_DIR)), \
                    mock.patch.object(run, 'server_cp', return_value=Path(SERVER_CP)), \
                    mock.patch.object(run, 'stop_preview_server'), \
                    mock.patch.object(run, 'execute', return_value=reply):
                run.generate(directory, 'agy')
            metrics = json.loads((directory / 'generator-metrics.json').read_text())
            self.assertEqual(metrics['wall_seconds'], 84.5)
            self.assertEqual(metrics['turns'], 12)
            self.assertEqual(metrics['input_tokens'], 41000)
            self.assertEqual(metrics['output_tokens'], 2200)
            self.assertEqual(metrics['check_calls'], 4)
            self.assertEqual(metrics['compile_retries'], 1)
            self.assertEqual(metrics['skill_bytes_read'], 58400)
            self.assertEqual(metrics['skill_read_calls'], 4)
            self.assertEqual(metrics['skill_unique_files'], 3)
            self.assertEqual(metrics['skill_files_read'], {'android-design/SKILL.md': {'reads': 2, 'bytes': 40700}})
            self.assertEqual(metrics['model'], 'Gemini 3.8 Flash (High)')
            self.assertNotIn('message', metrics)

            ok = {'C-valid': {'pass': True}}
            with mock.patch.object(run, 'render', return_value=(images, None)), \
                    mock.patch.object(run, 'run_checks', return_value=ok):
                evaluated = run.evaluate_case(case, out)
            self.assertEqual(evaluated['generator_seconds'], 84.5)
            self.assertEqual(evaluated['eval_minutes'], evaluated['minutes'])
            self.assertEqual(evaluated['generator_metrics'], metrics)

    def test_write_results_computes_medians_and_handles_missing_fields(self):
        case_full = {
            'name': 'music', 'surface': 'phone', 'status': 'passed',
            'minutes': 0.2, 'eval_minutes': 0.2, 'generator_seconds': 60.0,
            'generator_metrics': {
                'backend': 'agy', 'model': 'Gemini 3.8 Flash (High)', 'wall_seconds': 60.0,
                'turns': 10, 'input_tokens': 20000, 'output_tokens': 1200,
                'check_calls': 3, 'compile_retries': 0, 'skill_bytes_read': 58000,
            },
            'agent': {'cost': None, 'message': 'ok'},
            'checks': {'C-valid': {'pass': True}},
            'judge': {'R-one': {'pass': True}},
            'renders': [{'screen': 'plates', 'view': 'compact', 'brightness': 'light', 'png': 'plates-compact-light.png', 'pass': True}],
        }
        case_partial = {
            'name': 'finance', 'surface': 'phone', 'status': 'failed',
            'minutes': 0.3,
            'generator_metrics': {
                'backend': 'claude', 'model': 'claude-opus-4-1', 'wall_seconds': 120.0,
                'turns': 16, 'input_tokens': None, 'output_tokens': None,
                'check_calls': None, 'compile_retries': None, 'skill_bytes_read': None,
            },
            'agent': {'cost': 1.25, 'message': 'ok'},
            'checks': {'C-valid': {'pass': True}},
            'judge': {'R-one': {'pass': False, 'reason': 'unclear hierarchy'}},
            'renders': [{'screen': 'home', 'view': 'compact', 'brightness': 'light', 'png': 'home-compact-light.png', 'pass': True}],
        }
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            run.write_results(out, [case_full, case_partial], no_open=True)
            results_json = json.loads((out / 'results.json').read_text())
            summary_text = (out / 'summary.md').read_text()
            report_html = (out / 'report.html').read_text()

        medians = results_json['generator_medians']
        self.assertEqual(medians['wall_seconds'], 90.0)
        self.assertEqual(medians['turns'], 13)
        self.assertEqual(medians['output_tokens'], 1200)
        self.assertEqual(medians['skill_bytes_read'], 58000)
        self.assertEqual(medians['models'], ['Gemini 3.8 Flash (High)', 'claude-opus-4-1'])
        self.assertIn('Generator medians: wall 90.0s, turns 13', summary_text)
        self.assertIn('skill_bytes_read 58000', summary_text)
        self.assertIn('| music | phone | passed | 1/1 | 1/1 | 60.0 | 10 | 1200 | 0 | 58000 |', summary_text)
        self.assertIn('| finance | phone | failed | 1/1 | 0/1 | 120.0 | 16 | - | - | - |', summary_text)
        self.assertIn('gen 60.0s · eval 0.2 min · 10 turns · 1200 out tok · 3 checks · 0 retries · 58000 skill B', report_html)
        self.assertIn('<span>skill 58000 B</span>', report_html)
        self.assertIn('agent $1.25', report_html)
        self.assertNotIn('\u2014', summary_text)
        self.assertNotIn('\u2014', report_html)

    def test_start_preview_server_omits_headless_and_sets_no_backend_env(self):
        with tempfile.TemporaryDirectory() as tmp:
            directory = Path(tmp)
            fake_case(directory)
            seen_start = []
            seen_render_env = []

            def fake_subproc(cmd, **kwargs):
                if 'start' in cmd:
                    seen_start.append((cmd, kwargs.get('timeout'), 'ANDROID_DESIGN_PREVIEW_BACKEND' in kwargs.get('env', {})))
                    return subprocess.CompletedProcess(cmd, 0, '', '')
                seen_render_env.append('ANDROID_DESIGN_PREVIEW_BACKEND' in kwargs.get('env', {}))
                write_report(directory, valid=True, views=(('compact', 'light'),))
                return subprocess.CompletedProcess(cmd, 0, '', '')

            with mock.patch.object(run.subprocess, 'run', side_effect=fake_subproc):
                run._start_preview_server(
                    directory, Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
                images, error = run.render(
                    directory, binary=Path(BINARY), src=Path(SRC_DIR), bdir=Path(BOOTSTRAP_DIR),
                )
            self.assertEqual(seen_start, [([BINARY, 'start', str(directory)], 120, False)])
            self.assertEqual(seen_render_env, [False])
            self.assertIsNone(error)
            self.assertEqual(len(images), 1)

    def test_report_primary_first_prefers_explicit_primary_target(self):
        renders = [
            {"screen": "home", "view": "compact", "brightness": "light"},
            {"screen": "home", "view": "large", "brightness": "dark"},
            {"screen": "home", "view": "large", "brightness": "light"},
        ]
        ordered = report.primary_first(
            renders,
            "phone",
            primary_target={"view": "large", "brightness": "dark"},
        )
        self.assertEqual(
            (ordered[0]["view"], ordered[0]["brightness"]),
            ("large", "dark"),
        )
        fallback = report.primary_first(renders, "phone")
        self.assertEqual(
            (fallback[0]["view"], fallback[0]["brightness"]),
            ("compact", "light"),
        )


if __name__ == "__main__":
    unittest.main()
