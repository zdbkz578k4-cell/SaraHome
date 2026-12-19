# جسر OsmAnd · سارة هوم (OsmAnd bridge for Sara Home)

A small Android app of its own. While OsmAnd guides, it passes OsmAnd's next turn (the arrow, how far, the
street after it, the time and distance left) to Sara Home, which shows it on top of its card.

- `osmand/`: the bridge (`com.example.duohome.osmandbridge`). It binds OsmAnd's AIDL service
  (`net.osmand.aidl.OsmandAidlServiceV2`), subscribes to its navigation updates, and sends each one to the
  home as a plain message (a `Bundle` through a `Messenger`; see `BridgeService`).
- `osmand-api/`: OsmAnd's AIDL API, copied unchanged (see `osmand-api/NOTICE.md`).

The first time, OsmAnd asks the driver whether the bridge may see its guidance (newer OsmAnd), or the bridge
is allowed in OsmAnd → Plugins (older OsmAnd). The home offers the question with «اسمح في OsmAnd…».

Built with the rest of the project: `./gradlew :osmandbridge:assembleRelease` (signed with the car key, like
the home; `build-apk.sh` builds both).

## Licence

The bridge and the OsmAnd API it is built with are under the GNU General Public License, version 3 or later
(`LICENSE`). Sara Home itself is a separate program: it does not include this code and only exchanges messages
with the bridge. The bridge's icon is Material Symbols «turn_right» (Google, Apache 2.0).
