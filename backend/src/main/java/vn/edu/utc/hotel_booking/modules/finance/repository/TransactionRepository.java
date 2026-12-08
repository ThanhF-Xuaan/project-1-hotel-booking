package vn.edu.utc.hotel_booking.modules.finance.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;
import vn.edu.utc.hotel_booking.modules.finance.entity.Transaction;

import java.util.List;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long>, JpaSpecificationExecutor<Transaction> {

    List<Transaction> findByBookingId(Long bookingId);

    List<Transaction> findByPaymentId(Long paymentId);

    List<Transaction> findByGroupContractId(Long groupContractId);

    List<Transaction> findByServiceOrderId(Long serviceOrderId);
}
