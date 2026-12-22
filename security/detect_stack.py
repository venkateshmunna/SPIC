"""Framework-agnostic backend technology detector for DevSecOps workflows."""

from __future__ import annotations

import json
import sys
from pathlib import Path


def detect_stack(root: Path) -> dict:
    findings = {
        'languages': [],
        'frameworks': [],
        'package_files': [],
        'has_android': False,
        'has_web_frontend': False,
    }

    def add_unique(key: str, val: str) -> None:
        if val not in findings[key]:
            findings[key].append(val)

    # Check common manifest files (excluding .git and nested duplicate folders)
    skip = {'.git', 'node_modules', '.gradle', 'build', '__pycache__'}
    for path in root.rglob('*'):
        if any(part in skip for part in path.parts):
            continue
        if not path.is_file():
            continue
        rel = str(path.relative_to(root))
        if rel.startswith(('MAD-main/', 'MAD-main\\')):
            continue

        name = path.name.lower()
        if name in {'requirements.txt', 'pyproject.toml', 'pipfile'}:
            add_unique('languages', 'Python')
            add_unique('package_files', rel)
            text = path.read_text(encoding='utf-8', errors='ignore').lower()
            for fw, marker in [
                ('FastAPI', 'fastapi'),
                ('Django', 'django'),
                ('Flask', 'flask'),
                ('SQLAlchemy', 'sqlalchemy'),
            ]:
                if marker in text:
                    add_unique('frameworks', fw)
        elif name == 'package.json' and not rel.startswith(('selenium-tests', 'appium-tests', 'load-tests')):
            add_unique('languages', 'JavaScript/TypeScript')
            add_unique('package_files', rel)
            text = path.read_text(encoding='utf-8', errors='ignore').lower()
            for fw, marker in [('NestJS', '@nestjs/core'), ('Express', '"express"'), ('React', '"react"')]:
                if marker in text:
                    add_unique('frameworks', fw)
        elif name in {'pom.xml', 'build.gradle', 'build.gradle.kts'}:
            add_unique('package_files', rel)
            text = path.read_text(encoding='utf-8', errors='ignore').lower()
            if 'com.android.application' in text:
                findings['has_android'] = True
                add_unique('languages', 'Kotlin/Java (Android)')
                add_unique('frameworks', 'Jetpack Compose / Android')
            elif 'spring-boot' in text:
                add_unique('languages', 'Java/Kotlin')
                add_unique('frameworks', 'Spring Boot')
        elif name == 'go.mod':
            add_unique('languages', 'Go')
            add_unique('package_files', rel)
        elif name == 'gemfile':
            add_unique('languages', 'Ruby')
            add_unique('package_files', rel)
            if 'rails' in path.read_text(encoding='utf-8', errors='ignore').lower():
                add_unique('frameworks', 'Ruby on Rails')
        elif name == 'composer.json':
            add_unique('languages', 'PHP')
            add_unique('package_files', rel)
            if 'laravel' in path.read_text(encoding='utf-8', errors='ignore').lower():
                add_unique('frameworks', 'Laravel')
        elif name.endswith('.csproj'):
            add_unique('languages', 'C# / .NET')
            add_unique('package_files', rel)
            add_unique('frameworks', 'ASP.NET')
        elif name == 'index.html' and 'frontend' in rel.lower():
            findings['has_web_frontend'] = True

    return findings


if __name__ == '__main__':
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else Path('.')
    print(json.dumps(detect_stack(target), indent=2))
