-- 挂号号源 Redis 原子回补（落库失败补偿 / 退号 / 超时自动释放）
-- KEYS[1]: appt:stock:{scheduleId}
-- KEYS[2]: appt:booked:{scheduleId}
-- ARGV[1]: patientId
-- ARGV[2]: 是否从已预约集合移除（"1"-移除, "0"-保留）
-- 返回: 1-已回补库存, 0-库存 key 不存在（冷排班）
if redis.call('EXISTS', KEYS[1]) == 0 then
    if ARGV[2] == '1' and ARGV[1] ~= '' then
        redis.call('SREM', KEYS[2], ARGV[1])
    end
    return 0
end
redis.call('INCR', KEYS[1])
if ARGV[2] == '1' and ARGV[1] ~= '' then
    redis.call('SREM', KEYS[2], ARGV[1])
end
return 1
