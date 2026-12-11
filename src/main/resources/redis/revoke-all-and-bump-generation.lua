-- 회원의 리프레시 토큰을 모두 폐기하고 토큰 세대를 올린다 (한 번의 EVAL로 원자적으로 처리)
-- 세대가 오르면 그 전에 발급된 액세스 토큰(gen 클레임이 더 낮음)은 모두 무효가 된다.
-- 단일(standalone) Redis 전제: 토큰 키를 ARGV 접두사로 만들어 접근하므로 클러스터에서는 쓸 수 없다.
-- KEYS[1]: 회원별 토큰 목록 키 pawmap:refresh-member:{memberId}
-- KEYS[2]: 회원 토큰 세대 키 pawmap:token-gen:{memberId}
-- ARGV[1]: 토큰 키 접두사 (pawmap:refresh:)
-- ARGV[2]: 세대 키 TTL(초)
-- 반환: 새 세대
for _, hash in ipairs(redis.call('SMEMBERS', KEYS[1])) do
  redis.call('DEL', ARGV[1] .. hash)
end
redis.call('DEL', KEYS[1])
local generation = redis.call('INCR', KEYS[2])
redis.call('EXPIRE', KEYS[2], ARGV[2])
return generation
