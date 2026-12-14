-- 固定窗口原子限流
-- KEYS[1]: 限流 key（如 ai:triage:ratelimit:{patientId}）
-- ARGV[1]: 窗口时长（秒）
-- 返回: 当前窗口内的累计请求次数
local count = redis.call('INCR', KEYS[1])
if count == 1 then
    redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
end
return count
