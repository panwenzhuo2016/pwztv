"""Combine mobile and television manifest entries for the unified APK."""

from copy import deepcopy
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

ANDROID = '{http://schemas.android.com/apk/res/android}'
ET.register_namespace('android', ANDROID[1:-1])
ET.register_namespace('tools', 'http://schemas.android.com/tools')


# 合并手机电视清单并设置统一入口。
def generate(mobile, television, output):
    root = ET.parse(mobile).getroot()
    tv = ET.parse(television).getroot()
    app = root.find('application')
    tv_app = tv.find('application')
    if app is None or tv_app is None:
        raise ValueError('Application manifest is missing')
    existing = {(element.tag, element.get(ANDROID + 'name')) for element in root if element.tag != 'application'}
    for element in tv:
        key = (element.tag, element.get(ANDROID + 'name'))
        if element.tag != 'application' and key not in existing:
            root.insert(list(root).index(app), deepcopy(element))
            existing.add(key)
    location = next((item for item in root.findall('uses-feature')
                     if item.get(ANDROID + 'name') == 'android.hardware.location'), None)
    if location is None:
        location = ET.Element('uses-feature', {ANDROID + 'name': 'android.hardware.location'})
        root.insert(list(root).index(app), location)
    location.set(ANDROID + 'required', 'false')
    if tv_app.get(ANDROID + 'banner'):
        app.set(ANDROID + 'banner', '@drawable/ic_banner')
    home = app.find("activity[@android:name='.ui.activity.MobileHomeActivity']", {'android': ANDROID[1:-1]})
    if home is None:
        raise ValueError('Mobile home activity is missing')
    home.set(ANDROID + 'exported', 'false')
    mobile_live = app.find("activity[@android:name='.ui.activity.MobileLiveActivity']", {'android': ANDROID[1:-1]})
    if mobile_live is None:
        raise ValueError('Mobile live activity is missing')
    mobile_live.set(ANDROID + 'exported', 'false')
    filters = [deepcopy(item) for item in home.findall('intent-filter')]
    for item in home.findall('intent-filter'):
        home.remove(item)
    aliases = {'.ui.activity.HomeActivity', '.ui.activity.LiveActivity', '.ui.activity.CastActivity'}
    for item in list(app):
        if item.tag == 'activity-alias' and item.get(ANDROID + 'name') in aliases:
            app.remove(item)
    cast_filters = []
    for item in tv_app:
        if item.tag == 'activity-alias' and item.get(ANDROID + 'name') in aliases:
            continue
        copied = deepcopy(item)
        if copied.tag == 'activity' and copied.get(ANDROID + 'name') in {
                '.ui.activity.TvHomeActivity', '.ui.activity.TvLiveActivity', '.ui.activity.TvCastActivity'}:
            copied.set(ANDROID + 'exported', 'false')
        if copied.tag == 'activity' and copied.get(ANDROID + 'name') == '.ui.activity.TvHomeActivity':
            for intent_filter in copied.findall('intent-filter'):
                copied.remove(intent_filter)
        if copied.tag == 'activity' and copied.get(ANDROID + 'name') == '.ui.activity.TvCastActivity':
            cast_filters = [deepcopy(intent_filter) for intent_filter in copied.findall('intent-filter')]
            for intent_filter in copied.findall('intent-filter'):
                copied.remove(intent_filter)
        app.append(copied)
    entry = ET.SubElement(app, 'activity', {ANDROID + 'name': '.ui.activity.UnifiedEntryActivity',
                                          ANDROID + 'exported': 'true'})
    for intent_filter in filters:
        if any(item.get(ANDROID + 'name') == 'android.intent.action.MAIN' for item in intent_filter.findall('action')):
            ET.SubElement(intent_filter, 'category', {ANDROID + 'name': 'android.intent.category.LEANBACK_LAUNCHER'})
        entry.append(intent_filter)
    for intent_filter in cast_filters:
        entry.append(intent_filter)
    ET.SubElement(app, 'activity-alias', {ANDROID + 'name': '.ui.activity.HomeActivity',
                  ANDROID + 'targetActivity': '.ui.activity.UnifiedEntryActivity', ANDROID + 'exported': 'true'})
    ET.SubElement(app, 'activity-alias', {ANDROID + 'name': '.ui.activity.LiveActivity',
                  ANDROID + 'targetActivity': '.ui.activity.UnifiedEntryActivity', ANDROID + 'exported': 'true'})
    ET.SubElement(app, 'activity-alias', {ANDROID + 'name': '.ui.activity.CastActivity',
                  ANDROID + 'targetActivity': '.ui.activity.UnifiedEntryActivity', ANDROID + 'exported': 'true'})
    output.parent.mkdir(parents=True, exist_ok=True)
    ET.indent(root, space='    ')
    ET.ElementTree(root).write(output, encoding='utf-8', xml_declaration=True)


if __name__ == '__main__':
    if len(sys.argv) != 1:
        raise SystemExit('Usage: unified_manifest.py')
    root = Path(__file__).resolve().parent.parent
    generated = (root / 'app' / 'build' / 'generated').resolve()
    output = (generated / 'unified-manifest' / 'AndroidManifest.xml').resolve()
    if output.parent.parent != generated:
        raise SystemExit('Unified manifest destination is outside the build directory')
    # 合并手机电视清单并设置统一入口。
    generate(root / 'app' / 'src' / 'mobile' / 'AndroidManifest.xml',
             root / 'app' / 'src' / 'leanback' / 'AndroidManifest.xml', output)
