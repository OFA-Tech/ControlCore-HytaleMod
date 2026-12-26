# "Coming up" and "Track on HUD": design

Status: approved by the owner (2026-12-25) with the recommendations below, except the build order: "Track on HUD" first, then "Coming up". "Track on HUD" is built (API 2.13.0, `hub().tracking()`, `/cc-untrack`). "Coming up" (CC-911) and its Track button (CC-912) are being built in API 2.15.0; nothing of them is seen in game yet. Follows "Later release" in the [shared hub design](2026-12-23-shared-hub-design.md).
Neither needs the Guide. "Track on HUD" takes its idea from SupernaturalBloodlines, where a player pins one goal and sees it
as a small box on the screen. Marks: **[test]** to check in game, **[call]** my choice.

## Why

A player cannot see what is about to happen, or keep one goal in sight, without opening the hub again and again. Each mod
drawing its own box would put several on top of each other.

## Coming up

**The player sees** a card on Home with the next three things and how long until each: "Restart in 12 min", "Full moon in
2 h". Clicking it opens the whole list, soonest first. No card when there is nothing. Times are worked out when the page is
drawn.

**A mod hands over** an entry and who it is for (everyone, or one player):

```java
api.hub().upcoming().post(Upcoming.of("mymod:full-moon", title, at));             // everyone
api.hub().upcoming().post(player, Upcoming.of("mymod:smelter", title, at));       // one player
api.hub().upcoming().withdraw("mymod:full-moon");
```

`title` is a `Text`, so it follows the player's language. Posting the same id again replaces it. An entry goes away when
its time has passed. ControlCore keeps the list in memory and calls no mod code to draw it, so a slow or broken mod cannot
hold up Home. After a restart, mods post again.

ControlCore posts its own restart countdown and the time maintenance turns itself off.

**Limits [call]:** 50 entries for each mod and player, 50 for each mod for everyone, titles as long as the Waiting items'.

## Track on HUD

**The player sees** one small box: a title, one line, and if the mod gives them a bar or a countdown. It stays until they
stop it, pick another, or the mod ends it. It is stopped from the Home card or with `/cc-untrack`, and it has an entry among
the HUD elements, so the player and HUD rules can hide it as usual. It follows the look. Its place on screen, next to toasts
and warnings, is **[test]**.

**A mod hands over** the content when the player presses that mod's own Track button, and again when it changes:

```java
api.hub().tracking().track(player, Tracked.of("mymod:hunt", title, line).withProgress(3, 10));
api.hub().tracking().update(player, "mymod:hunt", tracked);   // does nothing if the player tracks something else
api.hub().tracking().end(player, "mymod:hunt");
Optional<String> tracked = api.hub().tracking().of(player);
```

- ControlCore draws it, so mods need no screen code.
- The newest `track` wins. A mod may call it only as the answer to the player's own click; we cannot check that, so the
  docs say it. An `update` never takes the place of another mod's box.
- The screen is redrawn at most once a second for each player. Only the latest content counts.
- It survives leaving and joining again, not a server restart **[call]**. A mod that wants that calls `track` on join,
  only for a player who had chosen it in that mod's own saved data.
- A row under **Coming up** has a **Track** button too. The box then counts down to that time.

## Rules for both

Every call has a command or page for the player's side: `/cc-upcoming`, `/cc-untrack`. A mod that is turned off loses its
entries and box at the restart that turns it off. Errors name the mod in the log. Three languages.

## Tests

Order, expiry and replacing by id; who sees an entry; the limits; a mod's update while another mod's box is shown; leaving
and joining; hidden HUD; the once-a-second redraw with an injected clock. In game: place, look and countdown.

## Open choices

| Choice | Options | Recommendation |
|---|---|---|
| How mods give "Coming up" entries | They post them / ControlCore asks them when Home is drawn | **Post.** No mod code while drawing |
| Game-time events (dusk, moon) | Mod works out a real time / a free text such as "in 2 days" | **Real time**, so the list can be ordered. The mod re-posts when it moves |
| Boxes at once | One / up to three | **One.** More fills the screen; raising it later breaks nothing |
| Announcements in "Coming up" | Yes / no | **No.** They repeat and would push the rest down |
| What to build first | Coming up / Track | **Decided: Track**, because a mod is waiting for `tracking()` |
