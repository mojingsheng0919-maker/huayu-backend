package com.huayu.flowerisle.b.portal.application;

import com.huayu.flowerisle.b.common.BizException;
import com.huayu.flowerisle.b.common.TimeProvider;
import com.huayu.flowerisle.b.portal.mapper.VisitDailyEntity;
import com.huayu.flowerisle.b.portal.mapper.VisitDailyMapper;
import com.huayu.flowerisle.b.portal.port.VisitDailyRecorder;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class VisitDailyService implements VisitDailyRecorder {

    private final VisitDailyMapper mapper;
    private final TimeProvider time;
    private final TransactionTemplate transactions;

    public VisitDailyService(
            VisitDailyMapper mapper,
            TimeProvider time,
            PlatformTransactionManager transactionManager) {
        this.mapper = mapper;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void record(LocalDate shanghaiDay, int uv, String source) {
        if (shanghaiDay == null
                || uv < 0
                || source == null
                || source.isBlank()
                || source.length() > 80) {
            throw BizException.validation("访问汇总参数非法");
        }
        transactions.executeWithoutResult(
                status -> {
                    LocalDateTime now = time.utcNow();
                    VisitDailyEntity entity = mapper.selectById(shanghaiDay);
                    if (entity == null) {
                        entity = new VisitDailyEntity();
                        entity.setVisitDate(shanghaiDay);
                        entity.setUv(uv);
                        entity.setSource(source.trim());
                        entity.setCreatedAt(now);
                        entity.setUpdatedAt(now);
                        entity.setVersion(1L);
                        mapper.insert(entity);
                    } else if (entity.getUv() != uv || !source.trim().equals(entity.getSource())) {
                        entity.setUv(uv);
                        entity.setSource(source.trim());
                        entity.setUpdatedAt(now);
                        entity.setVersion(entity.getVersion() + 1);
                        mapper.updateById(entity);
                    }
                });
    }
}
