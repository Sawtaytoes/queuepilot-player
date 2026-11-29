#!/usr/bin/env python3
"""Tests for the activity-record parser in tools/smoke.py: python3 tools/activity_records_test.py"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import smoke  # noqa: E402

APP = smoke.PACKAGE


def record(component, state, intent='act=android.intent.action.MAIN', state_key='state'):
    return (f'    * Hist #0: ActivityRecord{{1a2b u0 {component} t12}}\n'
            f'      packageName={component.split("/")[0]} processName={component.split("/")[0]}\n'
            f'      Intent {{ {intent} cmp={component} }}\n'
            f'      {state_key}={state} stopped={"true" if state == "STOPPED" else "false"} finishing=false\n')


def dump(*records):
    return 'ACTIVITY MANAGER ACTIVITIES (dumpsys activity activities)\nDisplay #0\n  Task id #12\n' + ''.join(records)


class ActivityRecordsTest(unittest.TestCase):
    def test_reads_the_apps_own_records(self):
        text = dump(record('com.google.android.tvlauncher/.MainActivity', 'RESUMED'),
                    record(f'{APP}/dev.queuepilot.player.MainActivity', 'STOPPED'))
        blocks = smoke.activity_records(text)
        self.assertEqual(len(blocks), 1)
        self.assertEqual(smoke.record_state(blocks[0]), 'STOPPED')

    def test_a_package_ending_with_the_apps_name_is_another_app(self):
        text = dump(record(f'com.example.{APP}/.MainActivity', 'STOPPED'),
                    record(f'x{APP}/.MainActivity', 'STOPPED'))
        self.assertEqual(smoke.activity_records(text), [])

    def test_only_the_state_line_counts(self):
        # An intent can carry any text, `stopped=true` and `state=STOPPED` among it.
        block = record(f'{APP}/dev.queuepilot.player.MainActivity', 'STOPPING',
                       intent='dat=queuepilot://x?state=STOPPED&stopped=true')
        self.assertEqual(smoke.record_state(smoke.activity_records(dump(block))[0]), 'STOPPING')

    def test_later_android_names_the_field_mState(self):
        block = record(f'{APP}/dev.queuepilot.player.MainActivity', 'STOPPED', state_key='mState')
        self.assertEqual(smoke.record_state(smoke.activity_records(dump(block))[0]), 'STOPPED')

    def test_each_record_is_its_own_block(self):
        text = dump(record(f'{APP}/dev.queuepilot.player.MainActivity', 'STOPPED'),
                    record(f'{APP}/dev.queuepilot.player.PlayerActivity', 'RESUMED'))
        self.assertEqual([smoke.record_state(b) for b in smoke.activity_records(text)],
                         ['STOPPED', 'RESUMED'])

    def test_a_record_without_a_state_line_has_no_state(self):
        self.assertIsNone(smoke.record_state('    * Hist #0: ActivityRecord{1 u0 a/.B t1}\n'))


if __name__ == '__main__':
    unittest.main()
