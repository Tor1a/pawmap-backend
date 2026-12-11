-- 리프레시 토큰 회전 (한 번의 EVAL로 원자적으로 처리)
-- 단일(standalone) Redis 전제: 회원별 목록 키와 그 안의 토큰 키를 ARGV 접두사로 만들어 접근하므로 클러스터에서는 쓸 수 없다.
-- KEYS[1]: 옛 토큰 키 pawmap:refresh:{oldHash}
-- KEYS[2]: 새 토큰 키 pawmap:refresh:{newHash}
-- ARGV[1]: 새 토큰 해시
-- ARGV[2]: 새 토큰 TTL(초)
-- ARGV[3]: 회원별 토큰 목록 키 접두사 (pawmap:refresh-member:)
-- ARGV[4]: 토큰 키 접두사 (pawmap:refresh:)
-- 반환: 'unknown' | 'reused:{memberId}' | 'rotated:{memberId}'
local memberId = redis.call('HGET', KEYS[1], 'memberId')
if not memberId then
  return 'unknown'
end
if redis.call('HGET', KEYS[1], 'used') == '1' then
  return 'reused:' .. memberId
end
-- HSET은 TTL을 바꾸지 않으므로 사용된 토큰은 원래 만료 시각까지 남는다 (재사용 감지용)
redis.call('HSET', KEYS[1], 'used', '1')
redis.call('HSET', KEYS[2], 'memberId', memberId, 'used', '0')
redis.call('EXPIRE', KEYS[2], ARGV[2])
local memberKey = ARGV[3] .. memberId
-- 만료되어 토큰 키가 사라진 해시는 목록에서 뺀다 (사용됐지만 아직 만료 전인 해시는 재사용 감지용으로 남긴다)
for _, hash in ipairs(redis.call('SMEMBERS', memberKey)) do
  if redis.call('EXISTS', ARGV[4] .. hash) == 0 then
    redis.call('SREM', memberKey, hash)
  end
end
redis.call('SADD', memberKey, ARGV[1])
redis.call('EXPIRE', memberKey, ARGV[2])
return 'rotated:' .. memberId
