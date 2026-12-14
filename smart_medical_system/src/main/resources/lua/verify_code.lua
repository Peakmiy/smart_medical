-- 原子校验验证码 + 失败计数 + 达上限立即作废
-- KEYS[1]: 验证码 key (sms:code:{phone})
-- KEYS[2]: 校验失败计数 key (sms:verify:fail:{phone})
-- ARGV[1]: 用户提交的验证码
-- ARGV[2]: 最大允许错误次数（如 5）
-- ARGV[3]: 失败计数 TTL（秒，与验证码有效期一致）
-- 返回值:
--   1 : 校验通过（已原子删除验证码和失败计数）
--   0 : 验证码不存在或已过期
--  -1 : 验证码错误（未达上限）
--  -2 : 验证码错误达到上限（已原子删除验证码和失败计数）
local stored = redis.call('GET', KEYS[1])
if not stored then
    return 0
end

if stored == ARGV[1] then
    redis.call('DEL', KEYS[1], KEYS[2])
    return 1
end

local maxAttempts = tonumber(ARGV[2])
local fails = redis.call('INCR', KEYS[2])
if fails == 1 then
    redis.call('EXPIRE', KEYS[2], tonumber(ARGV[3]))
end

if fails >= maxAttempts then
    redis.call('DEL', KEYS[1], KEYS[2])
    return -2
end

return -1
