# McMod
Minecraft Mod

## Defense torch

The Defense Torch is intended to be placed on the floor or a wall and available in the redstone creative tab. While placed, it fires a visible beam at each living target less than 10 blocks from the torch's center, dealing 1 damage every 5 ticks. It does not attack while held or stored; beams can pass through blocks.

Targets are configured by the entity type tag `mcmod:defense_torch_targets`, which defaults to `minecraft:creeper` and `minecraft:enderman`. A datapack can add entity types by providing `data/mcmod/tags/entity_type/defense_torch_targets.json` with a `values` list, or replace the defaults by also setting `"replace": true`.

The Java implementation still uses the old Creeper Torch identifiers and targets creepers directly; it must be updated before the renamed resources and target tag work in game.

## Long gravity piston

The piston can face in any of the six directions. The back (opposite the head) controls gravity range; the strongest redstone signal received on the other five sides, including the front, controls extension. Redstone signal level is divided by 3 and rounded up, so that a signal of 0 is range 0, 1-3 is range 1; 4-6 is range 2 and so on up to range 5. The piston moves one block per game tick. On extension it pushes adjacent blocks; on retraction it attracts movable blocks within gravity range, pulling them together against the head and removing gaps. Blocks outside the gravity range remain in place.

Destroying the base, a rod, or the head destroys the entire piston. Movement is instantaneous rather than animated. Block entities, other long pistons and blocks that vanilla pistons cannot move are not movable; movement pauses at unloaded chunks or obstacles. The piston does not move entities or reproduce vanilla slime/honey branching.

## Redstone processor

Right-click a redstone processor to edit its program. Each processor stores its own program, which is saved with the world. Press **Save** to store the program, or **Cancel** to discard the draft. Valid programs are applied immediately; invalid programs are retained for editing but are not evaluated, leaving the previous outputs unchanged.

Programs contain one or more assignments separated by semicolons or newlines. Connectors `cn`, `ce`, `cs`, `cw`, `cx`, and `co` map to the north, east, south, west, up, and down faces respectively. A connector on the left side of an assignment selects the output face; connectors in expressions read the input signal on that face. Output values are integers from 0 to 15.

### Example

For example, this program sets the south output when both north and east inputs are powered, and the west output when either input is powered:

```text
cs = cn > 0 and ce > 0 ? 15 : 0; cw = cn > 0 or ce > 0 ? 15 : 0
```

### Language

* parentheses: `()`
* boolean constants: `true`, `false`
* boolean operators: `and`, `or`
* integer literals: `-9999`–`9999`
* integer operators: `+`, `-`, `*`, `/`
* integer comparisons: `>`, `<`, `>=`, `<=`, `==`
* nested conditional expressions: `condition ? value : value`
* connector signal levels: `cn`, `ce`, `cs`, `cw`, `cx`, `co`
* ticks aka time: `t`
* local integer variables: `i1`, `ia`, `iFoo`, ... (maximum 6 alphanumeric characters)
* local boolean variables: `b1`, `ba`, `bFoo`, ... (maximum 6 alphanumeric characters)

Multiplication and division bind more tightly than addition and subtraction, and all arithmetic binds more tightly than comparisons. Arithmetic operators are left-associative. Integer division truncates toward zero, and division by zero evaluates to `0`. Integer literals are limited to -9999 through 9999. Arithmetic uses Java signed 32-bit integer behavior, including overflow, and assigned output values are clamped to 0–15.

Local variable names are case-sensitive and begin with `i` for integers or `b` for booleans, followed by one to five letters or digits. An uninitialized integer reads as `0`, and an uninitialized boolean reads as `false`. Assignments take effect immediately, so later statements in the same program see the new value; local integers are not clamped to the output range. Each processor keeps its own local values across evaluations and world saves. Values are reset when its program source changes, but retained when the same source is applied again.

The read-only variable `t` is the current world game tick, not the time of day. It is sampled once per program evaluation and wraps to a signed 32-bit integer. Programs that use `t` are reevaluated every game tick while the processor is loaded; programs that do not use it remain event-driven.

### Time-based activation

```text
b1 = i1 > 0 and cn == 0; i1 = cn; i2 = b1 ? t + 20 : i2; ce = t < i2 ? 15 : 0
```
