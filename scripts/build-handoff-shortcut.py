#!/usr/bin/env python3
"""Build the "Continue on iPhone" shortcut, which reads the JSON served by
crates/amuseic-app/src/bridge/ios_handoff.rs.

Usage:
  scripts/build-handoff-shortcut.py
      Update the template that AMuseic on macOS fills with its own address and signs.
  scripts/build-handoff-shortcut.py OUTPUT.shortcut
      Sign one that asks for the address when added, for Windows and Linux users.
      macOS only.
"""

import plistlib
import itertools
import subprocess
import sys
import tempfile
import uuid
from pathlib import Path

GREATER, LESS = 2, 0
VALUE = "Dictionary Value"
SLOT = "\ufffc"
TEMPLATE = Path(__file__).resolve().parent.parent / "assets/shortcuts/ios-handoff.plist"
ADDRESS_PLACEHOLDER = "@@address@@"
ids = itertools.count(1)


def new_id():
    """The same on every run, so the template only changes when the shortcut does."""
    return str(uuid.uuid5(uuid.NAMESPACE_URL, f"amuseic-ios-handoff-{next(ids)}")).upper()


def output(action, name):
    return {"Type": "ActionOutput", "OutputUUID": action["WFWorkflowActionParameters"]["UUID"], "OutputName": name}


def variable(name):
    return {"Type": "Variable", "VariableName": name}


def token(value):
    return {"Value": value, "WFSerializationType": "WFTextTokenAttachment"}


def text(template, *values):
    """`template` with each SLOT replaced by the next value."""
    slots = [i for i, char in enumerate(template) if char == SLOT]
    assert len(slots) == len(values)
    attachments = {f"{{{i}, 1}}": value for i, value in zip(slots, values)}
    return {"Value": {"string": template, "attachmentsByRange": attachments}, "WFSerializationType": "WFTextTokenString"}


def action(name, **parameters):
    return {
        "WFWorkflowActionIdentifier": f"is.workflow.actions.{name}",
        "WFWorkflowActionParameters": {"UUID": new_id(), **parameters},
    }


def get(source, key):
    return action("getvalueforkey", WFInput=token(source), WFDictionaryKey=key)


def count(value):
    return action("count", Input=token(value), WFCountType="Items")


def append(name, value):
    return action("appendvariable", WFVariableName=name, WFInput=token(value))


def when(value, condition, number, then, otherwise=()):
    group = new_id()
    start = action(
        "conditional",
        GroupingIdentifier=group,
        WFControlFlowMode=0,
        WFCondition=condition,
        WFNumberValue=number,
        WFInput={"Type": "Variable", "Variable": token(value)},
    )
    middle = [action("conditional", GroupingIdentifier=group, WFControlFlowMode=1), *otherwise] if otherwise else []
    return [start, *then, *middle, action("conditional", GroupingIdentifier=group, WFControlFlowMode=2)]


def repeat(items, body):
    group = new_id()
    return [
        action("repeat.each", GroupingIdentifier=group, WFControlFlowMode=0, WFInput=token(items)),
        *body,
        action("repeat.each", GroupingIdentifier=group, WFControlFlowMode=2),
    ]


def restart_if_first():
    """The saved position belongs to the first song, so a missing one starts the next from 0."""
    zero = action("number", WFNumberActionNumber="0")
    reset = action("setvariable", WFVariableName="Position", WFInput=token(output(zero, "Number")))
    return when(variable("Repeat Index"), LESS, "2", [zero, reset])


def find_in_library(filters, otherwise):
    """Add the first library song matching every (property, value), else run `otherwise`."""
    templates = [
        {"Operator": 4, "Values": {"String": text(SLOT, value)}, "Removable": True, "Property": name}
        for name, value in filters
    ]
    found = action(
        "filter.music",
        WFContentItemLimitEnabled=True,
        WFContentItemLimitNumber=1.0,
        WFContentItemFilter={
            "Value": {
                "WFActionParameterFilterPrefix": 1,
                "WFActionParameterFilterTemplates": templates,
                "WFContentPredicateBoundedDate": False,
            },
            "WFSerializationType": "WFContentPredicateTableTemplate",
        },
    )
    music = output(found, "Music")
    matches = count(music)
    return [found, matches, *when(output(matches, "Count"), GREATER, "0", [append("Songs", music)], otherwise)]


def catalog_songs(queue):
    ids = get(queue, "ids")
    missing = get(queue, "missing")
    found = action(
        "searchitunes",
        WFAttribute="Product ID",
        WFSearchTerm=text(SLOT, variable("Repeat Item")),
        WFItemLimit=100.0,
    )
    products = output(found, "iTunes Products")
    matches = count(products)
    add = when(output(matches, "Count"), GREATER, "0", [append("Songs", products)], restart_if_first())
    lookups = repeat(output(ids, VALUE), [found, matches, *add])
    return [ids, *lookups, missing, append("Missing", output(missing, VALUE))]


def library_songs(queue):
    songs = get(queue, "songs")
    parts = [get(variable("Repeat Item"), key) for key in ("title", "artist", "album")]
    title, artist, album = (output(part, VALUE) for part in parts)
    missing = [append("Missing", title), *restart_if_first()]
    by_artist = find_in_library([("Title", title), ("Artist", artist)], missing)
    by_album = find_in_library([("Title", title), ("Album", album)], by_artist)
    exact = find_in_library([("Title", title), ("Artist", artist), ("Album", album)], by_album)
    return [songs, *repeat(output(songs, VALUE), [*parts, *exact])]


def build(address_text, questions):
    address = action("gettext", WFTextActionText=address_text)
    fetch = action("downloadurl", WFURL=text(f"http://{SLOT}", output(address, "Text")), WFHTTPMethod="GET")
    queue = output(fetch, "Contents of URL")
    position = get(queue, "position")
    total = get(queue, "total")
    found = count(variable("Songs"))
    play = [
        action(
            "playmusic",
            WFMediaItems=token(variable("Songs")),
            WFPlayMusicActionShuffle="Off",
            WFPlayMusicActionRepeat="None",
        ),
        action("delay", WFDelayTime=1.0),
        action(
            "seek",
            WFSeekBehavior="To Time",
            WFTimeInterval={
                "Value": {"Unit": "sec", "Magnitude": variable("Position")},
                "WFSerializationType": "WFQuantityFieldValue",
            },
        ),
    ]
    nothing = [action("showresult", Text="AMuseic has no songs that this iPhone can play.")]
    report = action(
        "showresult",
        Text=text(
            f"Playing {SLOT} of {SLOT} songs. Not found:\n{SLOT}",
            output(found, "Count"),
            output(total, VALUE),
            variable("Missing"),
        ),
    )
    actions = [
        address,
        fetch,
        position,
        action("setvariable", WFVariableName="Position", WFInput=token(output(position, VALUE))),
        total,
        *catalog_songs(queue),
        *library_songs(queue),
        found,
        *when(output(found, "Count"), GREATER, "0", play, nothing),
        *when(output(found, "Count"), LESS, token(output(total, VALUE)), [report]),
    ]
    return {
        "WFWorkflowMinimumClientVersion": 900,
        "WFWorkflowMinimumClientVersionString": "900",
        "WFWorkflowClientVersion": "2605.0.5",
        "WFWorkflowIcon": {"WFWorkflowIconStartColor": 4282601983, "WFWorkflowIconGlyphNumber": 59511},
        "WFWorkflowTypes": [],
        "WFWorkflowInputContentItemClasses": [],
        "WFWorkflowOutputContentItemClasses": [],
        "WFWorkflowHasOutputFallback": False,
        "WFWorkflowImportQuestions": questions,
        "WFWorkflowActions": actions,
    }


def main():
    if len(sys.argv) == 1:
        TEMPLATE.parent.mkdir(exist_ok=True)
        TEMPLATE.write_bytes(plistlib.dumps(build(ADDRESS_PLACEHOLDER, [])))
        return
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    question = {
        "ActionIndex": 0,
        "Category": "Parameter",
        "ParameterKey": "WFTextActionText",
        "DefaultValue": "",
        "Text": "Paste the address from AMuseic: Speakers & TVs > Continue on iPhone",
    }
    with tempfile.TemporaryDirectory() as folder:
        unsigned = Path(folder) / "unsigned.shortcut"
        unsigned.write_bytes(plistlib.dumps(build("", [question])))
        subprocess.run(["shortcuts", "sign", "-m", "anyone", "-i", str(unsigned), "-o", sys.argv[1]], check=True)


if __name__ == "__main__":
    main()
