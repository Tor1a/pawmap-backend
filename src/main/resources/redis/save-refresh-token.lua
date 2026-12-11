-- 새 리프레시 토큰 저장 (토큰 키와 회원별 목록을 원자적으로 함께 기록)
-- 단일(standalone) Redis 전제: 회원별 목록의 토큰 키를 ARGV 접두사로 만들어 접근하므로 클러스터에서는 쓸 수 없다.
-- KEYS[1]: 토큰 키 pawmap:refresh:{hash}
-- KEYS[2]: 회원별 토큰 목록 키 pawmap:refresh-member:{memberId}
-- ARGV[1]: 토큰 해시, ARGV[2]: 회원 ID, ARGV[3]: TTL(초), ARGV[4]: 토큰 키 접두사 (pawmap:refresh:)
-- 만료되어 토큰 키가 사라진 해시는 목록에서 뺀다 (사용됐지만 아직 만료 전인 해시는 재사용 감지용으로 남긴다)
for _, hash in ipairs(redis.call('SMEMBERS', KEYS[2])) do
  if redis.call('EXISTS', ARGV[4] .. hash) == 0 then
    redis.call('SREM', KEYS[2], hash)
  end
end
redis.call('HSET', KEYS[1], 'memberId', ARGV[2], 'used', '0')
redis.call('EXPIRE', KEYS[1], ARGV[3])
redis.call('SADD', KEYS[2], ARGV[1])
redis.call('EXPIRE', KEYS[2], ARGV[3])
return 1
