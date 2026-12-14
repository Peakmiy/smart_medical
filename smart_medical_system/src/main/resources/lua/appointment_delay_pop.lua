-- 原子拉取并弹出到期未支付预约 ID
-- KEYS[1]: 延时队列 ZSet key（如 appointment:unpaid:delay）
-- ARGV[1]: 当前时间戳（毫秒）
-- ARGV[2]: 单次最大拉取条数
-- 返回: 已到期的预约 ID 列表
local items = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1], 'LIMIT', 0, tonumber(ARGV[2]))
if #items > 0 then
    redis.call('ZREM', KEYS[1], unpack(items))
end
return items
