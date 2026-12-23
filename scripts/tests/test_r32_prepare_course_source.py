"""R32 用真实 Git 工作树验证课程源码副本即使存在旧补丁也保持原样。"""

import os
from contextlib import ExitStack
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import prepare_course_source


class R32PrepareCourseSourceTest(unittest.TestCase):
    def test_tc_r32_gateway_revokes_token_on_mismatched_subject(self):
        """拒绝分支回收本次新令牌，核对成功时才交给调用方。"""
        sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
        from integrations.course.local_identity_gateway import guard_course_login

        revoked = []

        def upstream(path, method='GET', token=None, body=None):
            if path == '/auth/login':
                return 200, {'accessToken': 'fixture'}
            if path == '/auth/logout':
                revoked.append(token)
                return 204, None
            return 200, {'subject': '18', 'system': 'course'}

        request = {'username': 'staff', 'systems': ['course']}
        status, result = guard_course_login(upstream, request, lambda account, subject: subject == '17')
        self.assertEqual(403, status)
        self.assertNotIn('accessToken', result)
        self.assertEqual(['Bearer fixture'], revoked)
        status, result = guard_course_login(upstream, request, lambda account, subject: subject == '18')
        self.assertEqual(200, status)
        self.assertEqual('fixture', result['accessToken'])
        self.assertEqual(['Bearer fixture'], revoked)

    def test_tc_r32_ignores_legacy_patches_inside_linked_worktree(self):
        """交付仓库即使保留旧补丁，导出的源码也必须与老师提交相同。"""
        with tempfile.TemporaryDirectory(prefix='r32-prepare-') as temporary, ExitStack() as cleanup:
            for key in ('GIT_CEILING_DIRECTORIES', 'GIT_COMMON_DIR',
                        'GIT_DIR', 'GIT_INDEX_FILE', 'GIT_WORK_TREE'):
                if key in os.environ:
                    cleanup.callback(os.environ.__setitem__, key, os.environ.pop(key))
            base = Path(temporary)
            source = base / 'teacher-source'
            publication = base / 'publication'
            worktree = base / 'publication-review'
            file_name = 'backend/src/course.txt'
            self.initialize_repository(source, file_name, 'original')
            self.initialize_repository(publication, 'README.md', 'repository')
            self.git(publication, 'worktree', 'add', '--detach', str(worktree), 'HEAD')
            revision = self.git(source, 'rev-parse', 'HEAD')
            for name, old, new in (
                ('course-local-fixes.patch', 'original', 'local'),
                ('course-deployment-fixes.patch', 'local', 'deployment'),
                ('course-unified-login.patch', 'deployment', 'unified'),
            ):
                self.write_file(worktree, f'integrations/course/{name}',
                                self.patch_text(file_name, old, new))

            target = worktree / '.local' / 'course-prepared'
            with patch.object(prepare_course_source, 'ROOT', worktree), \
                    patch.object(prepare_course_source, 'TEACHER_COMMIT', revision):
                result = prepare_course_source.prepare(source, target)

            self.assertEqual(revision, result['teacherCommit'])
            self.assertEqual('original\n', (target / file_name).read_text(encoding='utf-8'))
            self.assertEqual('original\n', (source / file_name).read_text(encoding='utf-8'))
            self.assertEqual('', self.git(source, 'status', '--porcelain'))

    def initialize_repository(self, root, file_name, content):
        """创建具备固定测试作者的独立提交，供 Git archive 和工作树生成。"""
        root.mkdir()
        self.git(root, 'init', '--quiet')
        self.write_file(root, file_name, content + '\n')
        self.git(root, 'add', '--', file_name)
        self.git(root, '-c', 'user.name=R32 Fixture', '-c', 'user.email=r32@example.invalid',
                 '-c', 'commit.gpgSign=false', '-c', f'core.hooksPath={root / "no-hooks"}',
                 'commit', '--quiet', '-m', 'fixture')

    @staticmethod
    def git(root, *arguments):
        """调用真实 Git 并隔离命令输出。"""
        result = subprocess.run(['git', '-C', str(root), *arguments], env=os.environ.copy(),
                                capture_output=True, text=True)
        if result.returncode:
            raise AssertionError(f'Git {arguments[0]} failed\n{result.stderr.strip()}')
        return result.stdout.strip()

    @staticmethod
    def write_file(root, file_name, content):
        """以 LF 保存夹具内容，保持补丁跨平台可用。"""
        file = root / file_name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(content, encoding='utf-8', newline='\n')

    @staticmethod
    def patch_text(file_name, old, new):
        """构造只修改一行的补丁，便于验证依赖顺序。"""
        return (
            f'diff --git a/{file_name} b/{file_name}\n'
            f'--- a/{file_name}\n'
            f'+++ b/{file_name}\n'
            '@@ -1 +1 @@\n'
            f'-{old}\n'
            f'+{new}\n'
        )


if __name__ == '__main__':
    unittest.main()
