"""Create, move or cancel fictional visits on an explicitly selected disposable SDK emulator."""
import argparse
from datetime import datetime, timedelta
import re
import shlex
import subprocess
from zoneinfo import ZoneInfo

BASE = 'content://com.android.calendar'
FIRST = 'Demo clinic · Cedar'
SECOND = 'Demo clinic · Lake'


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--serial', required=True)
    args.add_argument('--lake', action='store_true', help='Move or cancel the second fictional visit')
    args.add_argument('action', choices=['create', 'move', 'tomorrow', 'cancel', 'add'])
    opt = args.parse_args()
    if not re.fullmatch(r'emulator-[0-9]+', opt.serial):
        raise ValueError('Only use a disposable Android SDK emulator')

    def shell(*cmd):
        text = subprocess.check_output(
            ['adb', '-s', opt.serial, 'shell', '-n', shlex.join(cmd)], text=True
        ).strip()
        if 'Error' in text or 'Exception' in text:
            raise RuntimeError(text)
        return text
    assert shell('getprop', 'ro.kernel.qemu') == '1'
    zone = ZoneInfo(shell('getprop', 'persist.sys.timezone') or 'UTC')
    today = datetime.fromtimestamp(int(shell('date', '+%s')), zone)

    def query(table, where):
        result = shell('content', 'query', '--uri', f'{BASE}/{table}',
                       '--projection', '_id', '--where', where)
        return [int(key) for key in re.findall(r'_id=(\d+)', result)]

    def calendar(name):
        ids = query('calendars', f"account_name='TihoQA' AND name='{name}' AND account_type='LOCAL'")
        if not ids and opt.action == 'create':
            shell('content', 'insert', '--uri',
                  BASE+'/calendars?caller_is_syncadapter=true&account_name=TihoQA&account_type=LOCAL',
                  '--bind', 'account_name:s:TihoQA', '--bind', 'account_type:s:LOCAL',
                  '--bind', 'ownerAccount:s:TihoQA', '--bind', 'name:s:'+name,
                  '--bind', 'calendar_displayName:s:'+name, '--bind', 'visible:i:1',
                  '--bind', 'calendar_access_level:i:700', '--bind', 'sync_events:i:1')
            ids = query('calendars', f"account_name='TihoQA' AND name='{name}' AND account_type='LOCAL'")
        assert len(ids) == 1, 'Use a clean emulator and run create first'
        return ids[0]

    def event(title, cal, days, hour):
        start = (today + timedelta(days=days)).replace(hour=hour, minute=30, second=0, microsecond=0)
        time = int(start.timestamp()*1000)
        where = f"calendar_id={cal} AND title='{title}'"
        ids = query('events', where)
        location = f'{BASE}/events'
        slots = ['--bind', f'dtstart:l:{time}', '--bind', f'dtend:l:{time+3600000}']
        if opt.action in ('create', 'add'):
            if ids:
                raise RuntimeError(f'Fixture already exists in {cal}')
            shell('content', 'insert', '--uri', location, '--bind', f'calendar_id:i:{cal}',
                  '--bind', 'title:s:'+title, '--bind', f'eventTimezone:s:{zone.key}',
                  '--bind', 'description:s:DESCRIPTION_ONLY_NOT_IN_TIHO',
                  '--bind', 'eventLocation:s:PLACE_ONLY_NOT_IN_TIHO', *slots)
        else:
            assert len(ids) == 1
            if opt.action == 'cancel':
                slots = ['--bind', 'eventStatus:i:2']
            else:
                slots += ['--bind', 'eventStatus:i:1']
            shell('content', 'update', '--uri', location+'/'+str(ids[0]), *slots)
        print(opt.action, title, 'event', query('events', where), start.isoformat())

    source = calendar('Personal demo')
    if opt.action == 'create':
        event(FIRST, source, 1, 14)
        event('Cinema', source, 1, 10)
        event('Excluded dentist', calendar('Other demo'), 4, 11)
    elif opt.action == 'add':
        event(SECOND, source, 1, 16)
    else:
        event(SECOND if opt.lake else FIRST, source, 3 if opt.action == 'move' else 1,
              16 if opt.lake else 15)


if __name__ == '__main__':
    main()
