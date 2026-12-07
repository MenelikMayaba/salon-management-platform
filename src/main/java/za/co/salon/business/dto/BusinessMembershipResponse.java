package za.co.salon.business.dto;

import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BusinessMembershipResponse {

    private Long membershipId;
    private Long businessId;
    private String businessName;
    private String role;
    private String status;
    private Instant joinedAt;
}
