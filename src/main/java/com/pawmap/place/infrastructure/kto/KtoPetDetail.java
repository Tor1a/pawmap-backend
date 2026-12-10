package com.pawmap.place.infrastructure.kto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * detailPetTour2의 반려동물 동반 정보.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KtoPetDetail(String contentid, String acmpyTypeCd, String acmpyPsblCpam, String acmpyNeedMtr,
		String etcAcmpyInfo, String relaAcdntRiskMtr) {
}
