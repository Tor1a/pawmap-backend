-- 리프레시 토큰 하나 폐기 (로그아웃, 한 번의 EVAL로 원자적으로 처리)
-- 단일(standalone) Redis 전제: 회원별 목록 키·세대 키·토큰 키를 ARGV 접두사로 만들어 접근하므로 클러스터에서는 쓸 수 없다.
-- KEYS[1]: 토큰 키 pawmap:refresh:{hash}
-- ARGV[1]: 토큰 해시
-- ARGV[2]: 회원별 토큰 목록 키 접두사 (pawmap:refresh-member:)
-- ARGV[3]: 토큰 키 접두사 (pawmap:refresh:)
-- ARGV[4]: 회원 토큰 세대 키 접두사 (pawmap:token-gen:)
-- ARGV[5]: 세대 키 TTL(초)
-- 반환: 'unknown' | 'revoked' | 'revoked-all'
local memberId = redis.call('HGET', KEYS[1], 'memberId')
if not memberId then
  return 'unknown'
end
local memberKey = ARGV[2] .. memberId
if redis.call('HGET', KEYS[1], 'used') == '1' then
  -- 이미 회전된 토큰: 갱신과 겹친 로그아웃이므로 재사용처럼 회원 토큰을 모두 폐기하고(회전으로 생긴 새 토큰 포함)
  -- 세대를 올려 겹친 갱신이 발급한 액세스 토큰도 무효로 만든다
  for _, hash in ipairs(redis.call('SMEMBERS', memberKey)) do
    redis.call('DEL', ARGV[3] .. hash)
  end
  redis.call('DEL', memberKey)
  redis.call('DEL', KEYS[1])
  local generationKey = ARGV[4] .. memberId
  redis.call('INCR', generationKey)
  redis.call('EXPIRE', generationKey, ARGV[5])
  return 'revoked-all'
end
redis.call('DEL', KEYS[1])
redis.call('SREM', memberKey, ARGV[1])
return 'revoked'
