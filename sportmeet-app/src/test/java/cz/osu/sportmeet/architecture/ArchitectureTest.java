
package cz.osu.sportmeet.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

class ArchitectureTest
{
    private static final JavaClasses CLASSES =
            new ClassFileImporter()
                    .withImportOption(new ImportOption.DoNotIncludeTests())
                    .importPackages("cz.osu.sportmeet");

    @Test
    void otherModulesMustNotAccessUserInternals()
    {
        noClasses()
                .that()
                .resideOutsideOfPackage("cz.osu.sportmeet.user..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "cz.osu.sportmeet.user.application..",
                        "cz.osu.sportmeet.user.domain..",
                        "cz.osu.sportmeet.user.persistence.."
                )
                .check(CLASSES);
    }

    @Test
    void otherModulesMustNotAccessEventInternals()
    {
        noClasses()
                .that()
                .resideOutsideOfPackage("cz.osu.sportmeet.event..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "cz.osu.sportmeet.event.application..",
                        "cz.osu.sportmeet.event.domain..",
                        "cz.osu.sportmeet.event.persistence.."
                )
                .check(CLASSES);
    }

    @Test
    void otherModulesMustNotAccessDiscussionInternals()
    {
        noClasses()
                .that()
                .resideOutsideOfPackage("cz.osu.sportmeet.discussion..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "cz.osu.sportmeet.discussion.application..",
                        "cz.osu.sportmeet.discussion.domain..",
                        "cz.osu.sportmeet.discussion.persistence.."
                )
                .check(CLASSES);
    }

    @Test
    void otherModulesMustNotAccessGroupInternals()
    {
        noClasses()
                .that()
                .resideOutsideOfPackage("cz.osu.sportmeet.group..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(
                        "cz.osu.sportmeet.group.application..",
                        "cz.osu.sportmeet.group.domain..",
                        "cz.osu.sportmeet.group.persistence.."
                )
                .check(CLASSES);
    }
}
