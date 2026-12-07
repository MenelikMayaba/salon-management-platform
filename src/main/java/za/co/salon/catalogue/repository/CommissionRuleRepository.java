package za.co.salon.catalogue.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.salon.catalogue.entity.CommissionRule;

import java.util.List;
import java.util.Optional;

public interface CommissionRuleRepository extends JpaRepository<CommissionRule, Long> {

    List<CommissionRule> findAllByEmployeeIdAndActiveTrue(Long employeeId);

    List<CommissionRule> findAllByEmployeeIdAndBusinessIdOrderByEffectiveFromDesc(Long employeeId, Long businessId);

    Optional<CommissionRule> findByIdAndEmployeeIdAndBusinessId(Long id, Long employeeId, Long businessId);
}
