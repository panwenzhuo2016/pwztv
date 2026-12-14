from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

import unified_resources


class UnifiedResourcesTest(unittest.TestCase):

    # 验证电视限定符排在夜间及密度限定符之前。
    def test_qualifier_order(self):
        # 将电视限定符插入资源目录的正确位置。
        self.assertEqual('values-television-night', unified_resources.television_directory('values-night'))
        # 将电视限定符插入资源目录的正确位置。
        self.assertEqual('drawable-television-hdpi-v27', unified_resources.television_directory('drawable-hdpi-v27'))

    # 验证限定符顺序及复制后的资源内容。
    def test_prepares_television_resources(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            source = root / 'source'
            defaults = root / 'defaults'
            output = root / 'output'
            entries = {
                'layout/example.xml': 'layout-television/example.xml',
                'layout/shared.xml': 'layout-television/shared.xml',
                'values/strings.xml': 'values-television/strings.xml',
                'values-zh-rCN/strings.xml': 'values-zh-rCN-television/strings.xml',
                'drawable-hdpi/icon.png': 'drawable-television-hdpi/icon.png',
                'drawable/ic_banner.png': 'drawable-television/ic_banner.png',
                'mipmap-anydpi-v26/icon.xml': 'mipmap-television-anydpi-v26/icon.xml',
            }
            for original in entries:
                path = source / original
                path.parent.mkdir(parents=True, exist_ok=True)
                if original.startswith('values'):
                    path.write_text('<resources><string name="tv_only">TV</string><string name="shared">TV</string></resources>', encoding='utf-8')
                else:
                    path.write_bytes(original.encode())
            (defaults / 'values').mkdir(parents=True)
            (defaults / 'values' / 'strings.xml').write_text('<resources><string name="shared">Phone</string></resources>', encoding='utf-8')
            (defaults / 'layout').mkdir()
            (defaults / 'layout' / 'shared.xml').write_text('<View/>', encoding='utf-8')
            # 生成电视限定资源并替换上次构建产物。
            unified_resources.prepare(source, output, (defaults,))
            for original, expected in entries.items():
                self.assertEqual((source / original).read_bytes(), (output / expected).read_bytes())
            self.assertEqual(b'drawable/ic_banner.png', (output / 'drawable/ic_banner.png').read_bytes())
            self.assertEqual(b'layout/example.xml', (output / 'layout/example.xml').read_bytes())
            self.assertFalse((output / 'layout/shared.xml').exists())
            fallback = ET.parse(output / 'values/unified_tv_strings.xml').getroot()
            self.assertEqual(['tv_only'], [item.get('name') for item in fallback])
            (output / 'stale').write_text('old', encoding='utf-8')
            # 生成电视限定资源并替换上次构建产物。
            unified_resources.prepare(source, output, (defaults,))
            self.assertFalse((output / 'stale').exists())


if __name__ == '__main__':
    unittest.main()
