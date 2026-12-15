"""Source binding and reviewed bootstrap extraction must fail closed."""
import json
import os
import pathlib
import tempfile
import unittest
from contextlib import ExitStack
import release_digest
import step
from test_private_state import replaced

BASE = pathlib.Path(__file__).resolve().parent


class AttestationTest(unittest.TestCase):
    def test_digest_binds_content_names_and_order_including_java_and_sql(self):
        import hashlib
        required = [
            'Backend/pom.xml', 'infrastructure/phase07/isolated/Dockerfile',
            '.github/workflows/backend-ci.yml', '.github/scripts/verify-phase07-ci.mjs',
            '.github/scripts/phase07-ci.test.mjs',
            'infrastructure/phase07/pending/V49__bounded_physical_capacity.sql',
            'infrastructure/postgres/21_configure_tenant_resource_policy.sql',
            'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07Capacity.java',
            'Backend/src/test/java/com/saaserp/erp/shared/tenant/infrastructure/credential/Phase07ProvisioningFixture.java',
            'Backend/src/main/java/Fixture.java',
            'Backend/src/main/resources/db/migration/platform/V1__fixture.sql',
        ]
        with tempfile.TemporaryDirectory() as temporary:
            root=pathlib.Path(temporary)
            for name in required:
                path=root/name
                path.parent.mkdir(parents=True,exist_ok=True)
                path.write_bytes(name.encode())
            expected=hashlib.sha256()
            for name in sorted(required):
                expected.update(name.encode()+b'\0'+name.encode()+b'\0')
            with replaced(release_digest,'ROOT',root):
                self.assertEqual(release_digest.digest(),expected.hexdigest())
                (root/'Backend/src/main/java/Fixture.java').write_text('changed source')
                self.assertNotEqual(release_digest.digest(),expected.hexdigest())

    def test_only_private_current_report_with_matching_source_can_attest(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary).resolve()
            state=root/'phase07-memory'
            state.mkdir(mode=0o700)
            report=state/'memory-report.json'
            report.write_text(json.dumps({'source_sha256':'measured-source'}))
            report.chmod(0o600)
            environment={'RUNNER_TEMP':str(root),'GITHUB_ACTIONS':'true'}
            with ExitStack() as stack:
                stack.enter_context(replaced(release_digest, 'digest', lambda:'measured-source'))
                stack.enter_context(replaced(os, 'environ', environment))
                import sys
                stack.enter_context(replaced(sys,'argv',['release_digest.py',str(report)]))
                release_digest.main()
                report.write_text(json.dumps({'source_sha256':'changed-source'}))
                with self.assertRaisesRegex(SystemExit,'Source changed'):
                    release_digest.main()
                sys.argv=['release_digest.py']
                with self.assertRaisesRegex(SystemExit,'Exactly'):
                    release_digest.main()
                sys.argv=['release_digest.py',str(root/'unapproved')]
                with self.assertRaises(ValueError):
                    release_digest.main()

    def test_all_reviewed_steps_extract_without_github_expressions_or_secret_log_directives(self):
        root=BASE.parents[2]
        for name in step.names:
            text=step.render(root,name)
            self.assertTrue(text.endswith('\n'))
            self.assertNotIn('${{',text)
            self.assertNotIn('echo "::add-mask::',text)
            self.assertNotIn('--host localhost',text)
            self.assertNotIn('-h localhost',text)
            self.assertNotIn('HICH_FIXTURE_ADMIN_HOST=localhost',text)
        with self.assertRaisesRegex(SystemExit,'Unknown'):
            step.render(root,'unapproved-shell')

    def test_missing_duplicate_or_unresolved_steps_are_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            root=pathlib.Path(temporary)
            workflow=root/'.github/workflows/backend-ci.yml'
            workflow.parent.mkdir(parents=True)
            header='      - name: '+step.names['roles']+'\n        run: |\n'
            for content in ('',header+'          true\n'+header+'          true\n',header+'          echo "${{ secrets.example }}"\n'):
                workflow.write_text(content)
                with self.assertRaises(SystemExit):
                    step.render(root,'roles')
            workflow.write_text(header+'          set -euo pipefail\n          echo "::add-mask::$generated"\n          true\n        env: ignored\n')
            self.assertEqual(step.render(root,'roles'),'set -euo pipefail\ntrue\n')


if __name__=='__main__':
    unittest.main()
