-- 挂号号源 Redis 原子预扣（未预热检测 + 患者防重 + 余号扣减）
-- KEYS[1]: appt:stock:{scheduleId}
-- KEYS[2]: appt:booked:{scheduleId}
-- ARGV[1]: patientId
-- ARGV[2]: booked key 兜底过期时间（秒）
-- 返回: 1-预扣成功, -1-号源已满, -2-患者已预约, -3-库存未预热
local stock = redis.call('GET', KEYS[1])
if not stock then
    return -3
end
if redis.call('SISMEMBER', KEYS[2], ARGV[1]) == 1 then
    return -2
end
if tonumber(stock) <= 0 then
    return -1
end
redis.call('DECR', KEYS[1])
redis.call('SADD', KEYS[2], ARGV[1])
local ttl = redis.call('TTL', KEYS[1])
if ttl and ttl > 0 then
    redis.call('EXPIRE', KEYS[2], ttl)
else
    local fallbackTtl = tonumber(ARGV[2])
    if fallbackTtl and fallbackTtl > 0 then
        redis.call('EXPIRE', KEYS[2], fallbackTtl)
    end
end
return 1
