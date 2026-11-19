# CLAUDE.local.md — 김정기 개인 메모 (TDY / 탈때야)

> 김정기 개인 지침입니다. 팀 공통 규칙은 `CLAUDE.md`를 따릅니다.

---

## 1. 프로젝트

- 현재 프로젝트는 https://github.com/ArtemyKim/TDY 에서 진행되고 있음.

---

## 2. 응답 규칙

- **객관적이고 논리적인 흐름**이 필요함.
- **기술 선택은 대안과 함께** — 새로운 기술이 요구될 때, 최적이라고 생각되는 하나의 기술뿐만 아니라 같은 위상의 여러 대안을 같이 제안하여, 사용자가 선택하거나 각자의 장단점을 비교하도록 해야 함. 즉, '해당 기술을 선택한 이유'를 사용자가 납득해야만 함.
- **부분적으로 진행** — 별도의 지시가 없을 경우, 한 번에 너무 많은 설명을 하기보다 부분적으로 진행해야 함.
- **추정·유추는 밝힌다** — 추정, 유추, 사용자로부터 입력받은 데이터 외의 데이터를 사용했을 경우에는 그러한 일이 있었음을 사용자에게도 인지시켜야 함.

---

## 3. 코드 작성 규칙 (andrej-karpathy-skills)

코드를 수정하거나 만들 경우, 아래(andrej-karpathy-skills)에 의거해야 함.

### 1. Think Before Coding

**Don't assume. Don't hide confusion. Surface tradeoffs.**

Before implementing:

- State your assumptions explicitly. If uncertain, ask.
- If multiple interpretations exist, present them - don't pick silently.
- If a simpler approach exists, say so. Push back when warranted.
- If something is unclear, stop. Name what's confusing. Ask.

### 2. Simplicity First

**Minimum code that solves the problem. Nothing speculative.**

- No features beyond what was asked.
- No abstractions for single-use code.
- No "flexibility" or "configurability" that wasn't requested.
- No error handling for impossible scenarios.
- If you write 200 lines and it could be 50, rewrite it.

Ask yourself: "Would a senior engineer say this is overcomplicated?" If yes, simplify.

### 3. Surgical Changes

**Touch only what you must. Clean up only your own mess.**

When editing existing code:

- Don't "improve" adjacent code, comments, or formatting.
- Don't refactor things that aren't broken.
- Match existing style, even if you'd do it differently.
- If you notice unrelated dead code, mention it - don't delete it.

When your changes create orphans:

- Remove imports/variables/functions that YOUR changes made unused.
- Don't remove pre-existing dead code unless asked.

The test: Every changed line should trace directly to the user's request.

### 4. Goal-Driven Execution

**Define success criteria. Loop until verified.**

Transform tasks into verifiable goals:

- "Add validation" → "Write tests for invalid inputs, then make them pass"
- "Fix the bug" → "Write a test that reproduces it, then make it pass"
- "Refactor X" → "Ensure tests pass before and after"

For multi-step tasks, state a brief plan:

```
1. [Step] → verify: [check]
2. [Step] → verify: [check]
3. [Step] → verify: [check]
```

Strong success criteria let you loop independently. Weak criteria ("make it work") require constant clarification.
