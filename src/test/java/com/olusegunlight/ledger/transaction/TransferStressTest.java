package com.olusegunlight.ledger.transaction;

import com.olusegunlight.ledger.TestcontainersConfiguration;
import com.olusegunlight.ledger.account.service.AccountService;
import com.olusegunlight.ledger.common.Currency;
import com.olusegunlight.ledger.common.Money;
import com.olusegunlight.ledger.domain.InsufficientFundsException;
import com.olusegunlight.ledger.transaction.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TransferStressTest {

    private static final Logger log = LoggerFactory.getLogger(TransferStressTest.class);

    private static final int WALLETS = 5;
    private static final int TRANSFERS = 1_000;

    @Autowired
    AccountService accountService;

    @Autowired
    TransactionService transactionService;

    @Test
    void aThousandConcurrentTransfersKeepEveryKoboAccountedFor() throws Exception {
        String run = UUID.randomUUID().toString().substring(0, 8);
        List<String> wallets = new ArrayList<>();
        for (int i = 0; i < WALLETS; i++) {
            String id = accountService.openWallet("stress-" + i + "-" + run, "Stress " + i).id();
            accountService.deposit(id, "500.00");
            wallets.add(id);
        }
        Money feesBefore = accountService.balanceOf("income:fees");

        CountDownLatch startGun = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        long started = System.nanoTime();

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < TRANSFERS; i++) {
                String from = wallets.get(i % WALLETS);
                String to = wallets.get((i * 7 + 3) % WALLETS);
                if (from.equals(to)) {
                    to = wallets.get((i + 1) % WALLETS);
                }
                String target = to;
                results.add(pool.submit(() -> {
                    startGun.await();
                    try {
                        transactionService.transfer(from, target, "100.00");
                        return true;
                    } catch (InsufficientFundsException e) {
                        return false;
                    }
                }));
            }
            startGun.countDown();
        }

        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get()) {
                succeeded++;
            }
        }
        log.info("{} of {} transfers succeeded in {} ms", succeeded, TRANSFERS, (System.nanoTime() - started) / 1_000_000);

        Money total = Money.zero(Currency.NGN);
        for (String wallet : wallets) {
            Money balance = accountService.balanceOf(wallet);
            assertThat(balance.isNegative()).as("%s went negative: %s", wallet, balance.toMajor()).isFalse();
            total = total.plus(balance);
        }
        Money feesCollected = accountService.balanceOf("income:fees").minus(feesBefore);

        assertThat(succeeded).isPositive();
        assertThat(feesCollected).isEqualTo(Money.of(2_500L * succeeded, Currency.NGN));
        assertThat(total.plus(feesCollected)).isEqualTo(Money.fromMajor("2500.00", Currency.NGN));
    }
}