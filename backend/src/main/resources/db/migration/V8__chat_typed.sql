-- V8: 직접 쓴 글 표시 (docs/API.md §12-1)
--
-- 글 종류(kind)는 이제 **쓴 사람이 고른다** — 직접 쓴 제보도 혼잡도·좌석·통과로 올릴 수 있어야
-- 유효시간이 제대로 걸리기 때문이다("정류장에 사람 별로 없어요" 가 24시간 멀쩡해 보이면 안 된다).
--
-- 그러면 종류를 바꿔 자유글 제한(하루 3개·신뢰도 0~29 금지)을 피할 수 있으므로, **제한은 종류와 따로 본다**:
-- 원탭 문구와 글자가 같지 않은 글 = 직접 쓴 글(typed) 이 제한 대상이다. 고른 종류와 상관없다.
ALTER TABLE chat_messages ADD COLUMN typed BOOLEAN NOT NULL DEFAULT FALSE;

-- 지금까지는 원탭 문구와 글자가 같은 것만 종류가 붙었으므로, 자유글(FREE)이 곧 직접 쓴 글이었다
UPDATE chat_messages SET typed = (kind = 'FREE');
