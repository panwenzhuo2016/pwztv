"""Prepare television-qualified resources for the unified Android build."""

from pathlib import Path
import re
import shutil
import sys
import tempfile
from copy import deepcopy
import xml.etree.ElementTree as ET

ET.register_namespace('xliff', 'http://schemas.android.com/apk/res-auto')
ET.register_namespace('tools', 'http://schemas.android.com/tools')


# 获取资源声明的类型和名称。
def value_key(element):
    name = element.get('name')
    kind = element.get('type') if element.tag == 'item' else element.tag
    if kind in ('string-array', 'integer-array'):
        kind = 'array'
    return (kind, name) if kind and name else None


# 汇总公共和手机端已有的资源名称。
def existing_resources(roots):
    keys = set()
    for root in roots:
        if not root.is_dir():
            continue
        for path in root.rglob('*'):
            if not path.is_file():
                continue
            relative = path.relative_to(root)
            kind = relative.parts[0].split('-')[0]
            if kind == 'values' and path.suffix == '.xml':
                for element in ET.parse(path).getroot():
                    # 获取资源声明的类型和名称。
                    key = value_key(element)
                    if key:
                        keys.add(key)
            elif kind != 'values':
                name = path.name.split('.')[0]
                keys.add((kind, name))
    return keys


# 将电视限定符插入资源目录的正确位置。
def television_directory(name):
    parts = name.split('-')
    index = next((i for i, part in enumerate(parts[1:], 1)
                  if part in {'night', 'notnight', 'ldpi', 'mdpi', 'tvdpi', 'hdpi', 'xhdpi', 'xxhdpi',
                              'xxxhdpi', 'nodpi', 'anydpi'} or re.fullmatch(r'v\d+', part)), len(parts))
    return '-'.join(parts[:index] + ['television'] + parts[index:])


# 生成电视限定资源并替换上次构建产物。
def prepare(source, destination, defaults=()):
    source = source.resolve()
    destination = destination.resolve()
    if not source.is_dir() or source == destination or source in destination.parents or destination in source.parents:
        raise ValueError('Invalid television resource paths')
    # 汇总公共和手机端已有的资源名称。
    existing = existing_resources(defaults)
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='unified-tv-', dir=destination.parent) as temporary:
        staged = Path(temporary) / 'res'
        staged.mkdir()
        for path in source.rglob('*'):
            if not path.is_file():
                continue
            relative = path.relative_to(source)
            # 将电视限定符插入资源目录的正确位置。
            target = staged / television_directory(relative.parts[0]) / Path(*relative.parts[1:])
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(path, target)
            kind = relative.parts[0].split('-')[0]
            if kind == 'values' and path.suffix == '.xml':
                original = ET.parse(path).getroot()
                fallback_values = ET.Element('resources')
                for element in original:
                    # 获取资源声明的类型和名称。
                    key = value_key(element)
                    if key and key not in existing:
                        fallback_values.append(deepcopy(element))
                if len(fallback_values):
                    fallback = staged / relative.parts[0] / ('unified_tv_' + path.name)
                    fallback.parent.mkdir(parents=True, exist_ok=True)
                    ET.indent(fallback_values, space='    ')
                    ET.ElementTree(fallback_values).write(fallback, encoding='utf-8', xml_declaration=True)
            elif (kind, path.name.split('.')[0]) not in existing:
                fallback = staged / relative
                fallback.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(path, fallback)
        if destination.exists():
            shutil.rmtree(destination)
        staged.rename(destination)


if __name__ == '__main__':
    if len(sys.argv) != 1:
        raise SystemExit('Usage: unified_resources.py')
    root = Path(__file__).resolve().parent.parent
    generated = (root / 'app' / 'build' / 'generated').resolve()
    destination = (generated / 'unified-tv-res').resolve()
    if destination.parent != generated:
        raise SystemExit('Unified resource destination is outside the build directory')
    # 生成电视限定资源并替换上次构建产物。
    prepare(root / 'app' / 'src' / 'leanback' / 'res', destination,
            (root / 'app' / 'src' / 'main' / 'res', root / 'app' / 'src' / 'mobile' / 'res'))
