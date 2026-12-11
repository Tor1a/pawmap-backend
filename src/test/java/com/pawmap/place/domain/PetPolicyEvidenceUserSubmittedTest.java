package com.pawmap.place.domain;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PetPolicyEvidenceUserSubmittedTest {

	@ParameterizedTest
	@CsvSource({ "INDOOR, ALL_AREAS", "OUTDOOR_ONLY, PARTIAL", "PARTIAL, PARTIAL" })
	void visitedAreaBecomesScope(SubmittedVisitArea area, AccompanyScope scope) {
		PetPolicyEvidence evidence = PetPolicyEvidence.userSubmitted(new SourceRecordId("u"), Set.of(PetType.DOG), area,
				LocalDate.of(2026, 12, 11));

		assertThat(evidence.source()).isEqualTo(PetDataSource.USER);
		assertThat(evidence.scope()).isEqualTo(scope);
		assertThat(evidence.allowedPets()).containsExactly(PetType.DOG);
		assertThat(evidence.sizeLimit()).isEmpty();
		assertThat(evidence.conditions()).isEmpty();
		assertThat(evidence.extraFee()).isEmpty();
		assertThat(evidence.verifiedOn()).isEqualTo(LocalDate.of(2026, 12, 11));
	}

}
