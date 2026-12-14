-- 分布式防重锁原子释放（仅当锁持有者 token 匹配时才删除，防误删他人锁）
-- KEYS[1]: 锁 key（如 lock:appt:create:{patientId}:{scheduleId}）
-- ARGV[1]: 加锁时写入的唯一 token
-- 返回: 1-释放成功 0-锁已过期或非当前持有者
if redis.call('GET', KEYS[1]) == ARGV[1] then
    return redis.call('DEL', KEYS[1])
end
return 0
