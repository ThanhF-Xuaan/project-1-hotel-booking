package vn.edu.utc.hotel_booking.modules.finance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.edu.utc.hotel_booking.modules.finance.entity.MasterFolioTransaction;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterFolioTransactionRepository extends JpaRepository<MasterFolioTransaction, Long> {

    List<MasterFolioTransaction> findByMasterFolioIdOrderByPostedAtDescIdDesc(Long masterFolioId);

    Optional<MasterFolioTransaction> findByMasterFolioIdAndTransactionTypeAndSourceTypeAndSourceId(
            Long masterFolioId,
            String transactionType,
            String sourceType,
            Long sourceId
    );
}
