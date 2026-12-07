package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import domain.statemachine.workflow.{StateMachineWorkflowAbi => WorkflowAbi, DocumentSummaryStateMachineWorkflow1}
import domain.statemachine.providedapi.{StateMachineProvidedApiAbi => ProvidedAbi, DocumentSummaryStateMachineProvidedApi1}
import org.goldenport.Consequence
import org.goldenport.cncf.workflow.{GeneratedEntryWorkflowAbi, WorkflowInstancePersistence}

/**
 * Fixed TEAI entry declaration admission through the native CNCF contract.
 *
 * @since Oct.  2, 2026
 * @version Dec.  7, 2026
 */
object DocumentSummaryEntryBinding {
  def bindC(
    workflowAbi: WorkflowAbi.WorkflowDescriptor,
    providedApiAbi: ProvidedAbi.WorkflowDescriptor
  ): Consequence[WorkflowInstancePersistence.DefinitionBinding] = {
    (workflowAbi.states, providedApiAbi.providedOperations) match {
      case (Vector(state), Vector(operation)) if
          workflowAbi.identity == "DocumentSummary" &&
          workflowAbi.version == "document-summary-v1" &&
          providedApiAbi.identity == "DocumentSummary" &&
          providedApiAbi.version == "document-summary-v1" &&
          providedApiAbi.generator == GeneratedEntryWorkflowAbi.providedGeneratorIdentity &&
          state.name == "Pending" &&
          operation.service == "SummaryWorkflowService" &&
          operation.name == "startSummary" =>
        (workflowAbi.source.root.line, workflowAbi.source.definition.line,
          providedApiAbi.source.root.line, providedApiAbi.source.definition.line,
          state.source.line, operation.source.line,
          operation.inputType, operation.resultType) match {
          case (Some(rootline), Some(definitionline), Some(providedrootline),
              Some(provideddefinitionline), Some(stateline), Some(operationline),
              Some(inputtype), Some(resulttype)) if
              rootline > 0 && definitionline > 0 &&
              rootline == providedrootline && definitionline == provideddefinitionline &&
              inputtype == "FileArrivedCommand" && resulttype == "GoalOutcomeResult" =>
            WorkflowInstancePersistence.bindEntryDefinitionC(GeneratedEntryWorkflowAbi.Definition(
              workflowSchema = workflowAbi.schemaVersion,
              providedApiSchema = providedApiAbi.schemaVersion,
              providedGenerator = providedApiAbi.generator,
              workflowIdentity = workflowAbi.identity,
              workflowRevision = workflowAbi.version,
              providedWorkflowIdentity = providedApiAbi.identity,
              providedWorkflowRevision = providedApiAbi.version,
              sourceResource = "src/main/cozy/document-summary.cml",
              rootLine = rootline,
              definitionLine = definitionline,
              providedRootLine = providedrootline,
              providedDefinitionLine = provideddefinitionline,
              states = Vector(GeneratedEntryWorkflowAbi.State(state.name, stateline)),
              actionCount = workflowAbi.actions.size,
              requiredOperationCount = workflowAbi.requiredOperations.size,
              providedOperationCount = providedApiAbi.providedOperations.size,
              startOperation = GeneratedEntryWorkflowAbi.StartOperation(
                operation.service, operation.name,
                inputtype, resulttype, operationline
              )
            ))
          case _ => _contract_conflict
        }
      case _ => _contract_conflict
    }
  }

  def bindGeneratedC: Consequence[WorkflowInstancePersistence.DefinitionBinding] = {
    bindC(DocumentSummaryStateMachineWorkflow1.workflow, DocumentSummaryStateMachineProvidedApi1.workflow)
  }

  private def _contract_conflict: Consequence[WorkflowInstancePersistence.DefinitionBinding] = {
    Consequence.stateConflict("generated DocumentSummary entry ABI does not match the TEAI contract")
  }
}
