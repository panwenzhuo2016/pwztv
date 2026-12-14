from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

import unified_manifest


class UnifiedManifestTest(unittest.TestCase):

    # 反查统一清单包含两端页面及兼容入口。
    def test_combines_device_entries_and_launch_filters(self):
        root = Path(__file__).resolve().parent.parent
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / 'AndroidManifest.xml'
            # 合并手机电视清单并设置统一入口。
            unified_manifest.generate(root / 'app/src/mobile/AndroidManifest.xml',
                                      root / 'app/src/leanback/AndroidManifest.xml', output)
            manifest = ET.parse(output).getroot()
            app = manifest.find('application')
            self.assertEqual('@drawable/ic_banner', app.get(unified_manifest.ANDROID + 'banner'))
            name = unified_manifest.ANDROID + 'name'
            target = unified_manifest.ANDROID + 'targetActivity'
            location = next(item for item in manifest.findall('uses-feature')
                            if item.get(name) == 'android.hardware.location')
            self.assertEqual('false', location.get(unified_manifest.ANDROID + 'required'))
            activities = {item.get(name): item for item in app.findall('activity')}
            self.assertIn('.ui.activity.MobileHomeActivity', activities)
            self.assertIn('.ui.activity.TvHomeActivity', activities)
            self.assertIn('.ui.activity.UnifiedEntryActivity', activities)
            self.assertEqual('true', activities['.ui.activity.UnifiedEntryActivity'].get(unified_manifest.ANDROID + 'exported'))
            for component in ('.ui.activity.MobileHomeActivity', '.ui.activity.MobileLiveActivity',
                              '.ui.activity.TvHomeActivity', '.ui.activity.TvLiveActivity'):
                self.assertEqual('false', activities[component].get(unified_manifest.ANDROID + 'exported'))
            aliases = {item.get(name): item for item in app.findall('activity-alias')}
            self.assertEqual(len(aliases), len(app.findall('activity-alias')))
            self.assertEqual('.ui.activity.UnifiedEntryActivity', aliases['.ui.activity.HomeActivity'].get(target))
            self.assertEqual('.ui.activity.UnifiedEntryActivity', aliases['.ui.activity.LiveActivity'].get(target))
            self.assertEqual('.ui.activity.UnifiedEntryActivity', aliases['.ui.activity.CastActivity'].get(target))
            self.assertEqual('false', activities['.ui.activity.TvCastActivity'].get(unified_manifest.ANDROID + 'exported'))
            actions = {item.get(name) for item in activities['.ui.activity.UnifiedEntryActivity'].iter('action')}
            self.assertIn('${applicationId}.cast', actions)
            self.assertTrue({'android.intent.action.MAIN', 'android.intent.action.SEND',
                             'android.intent.action.VIEW'}.issubset(actions))
            categories = {item.get(name) for item in activities['.ui.activity.UnifiedEntryActivity'].iter('category')}
            self.assertIn('android.intent.category.LAUNCHER', categories)
            self.assertIn('android.intent.category.LEANBACK_LAUNCHER', categories)
            self.assertFalse(activities['.ui.activity.MobileHomeActivity'].findall('intent-filter'))
            self.assertFalse(activities['.ui.activity.TvHomeActivity'].findall('intent-filter'))


if __name__ == '__main__':
    unittest.main()
