---
paths:
  - "**/*.java"
---

# Java style

Follow standard Java style conventions and this repo’s formatter profile (`eclipse_formatter.xml`, `mvn formatter:format`). Use 4-space indent, Java 8 APIs only, packages under `com.traneptora.jxlatte`.

## Qualify instance members

Always use `this.` or `super.` for instance fields and methods. Do not leave them unqualified.

- Call methods defined on the parent class with `this.` (inherited API).
- Use `super.` when you intentionally need the superclass field or implementation (e.g. inside an override).

```java
// BAD
width = size;
process();

// GOOD
this.width = this.size;
this.process();
super.onReset();
```

## Copying

Prefer copy constructors (or other explicit copy APIs) over `Object.clone()` / `Cloneable`.

## Assertions

Use `assert` only in the lowest-level methods, and only for exceptional cases that are strictly necessary (internal invariants). Do not use assertions as public API input validation.

## Collections

Methods that produce and return a collection should return an empty collection when there are no results (`Collections.emptyList()`, etc.), not `null`, except in rare justified cases.

```java
// BAD
return null;

// GOOD
return Collections.emptyList();
```
