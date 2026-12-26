import React, { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
} from '@mui/material';
import { Area, Origin, Question, Subject, Test } from '../../types';
import {
  getAreas,
  getOrigins,
  getSubjectsByArea,
  getTests,
  updateQuestion,
} from '../../services/api';
import { PALETTE_COLORS } from '../../theme/theme';
import { useAuth } from '../../context/AuthContext';
import { useNotification } from '../../context/NotificationContext';
import { QuestionFormFields } from './QuestionFormFields';
import {
  FormAlternative,
  extractAlternativeImagesAndText,
  serializeAlternativesForApi,
} from '../../utils/questionFormUtils';

export interface EditQuestionModalProps {
  open: boolean;
  question: Question | null;
  onClose: () => void;
  onUpdated?: (updatedQuestion?: Question) => void;
}

export const EditQuestionModal: React.FC<EditQuestionModalProps> = ({
  open,
  question,
  onClose,
  onUpdated,
}) => {
  const { user, isAdmin } = useAuth();

  const [enunciado, setEnunciado] = useState('');
  const [identifier, setIdentifier] = useState('');
  const [year, setYear] = useState<number | ''>(new Date().getFullYear());
  const [originId, setOriginId] = useState<number | ''>('');
  const [areaId, setAreaId] = useState<number | ''>('');
  const [subjectId, setSubjectId] = useState<number | ''>('');
  const [testId, setTestId] = useState<number | ''>('');
  const [textualReferenceId, setTextualReferenceId] = useState<number | ''>('');
  const [isPublic, setIsPublic] = useState<boolean>(true);

  // Imagens do enunciado
  const [images, setImages] = useState<string[]>([]);

  // Alternativas
  const [alternatives, setAlternatives] = useState<FormAlternative[]>([]);
  const [correctAltIndex, setCorrectAltIndex] = useState<number>(0);
  const [isAnnulled, setIsAnnulled] = useState<boolean>(false);

  const [origins, setOrigins] = useState<Origin[]>([]);
  const [areas, setAreas] = useState<Area[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [tests, setTests] = useState<Test[]>([]);
  const [loading, setLoading] = useState(false);
  const { notifyError, notifySuccess } = useNotification();
  const setErrorMessage = (msg: string | null) => {
    if (msg) {
      notifyError(msg);
    }
  };

  useEffect(() => {
    if (open && question) {
      setEnunciado(question.enunciado || '');
      setIdentifier(question.identifier || '');
      setYear(question.year || new Date().getFullYear());
      setOriginId(question.originId || '');
      setAreaId(question.areaId || '');
      setSubjectId(question.subjectId || '');
      setTestId(question.testId || '');
      setTextualReferenceId(
        question.textualReferenceId || question.textualReference?.id
          ? Number(question.textualReferenceId || question.textualReference?.id)
          : ''
      );
      setIsPublic(question.isPublic !== undefined ? question.isPublic : true);
      setImages(question.images || []);

      const qAlts = question.alternatives || [];
      const isAnn = qAlts.length > 0 && qAlts.every((a) => a.isCorrect);
      setIsAnnulled(isAnn);

      // Extrai imagens contidas em markdown no texto de cada alternativa
      const parsedAlts: FormAlternative[] = qAlts.map((a) => {
        const { cleanText, images: extractedImgs } = extractAlternativeImagesAndText(
          a.text,
          a.images || []
        );
        return {
          id: a.id,
          identifier: a.identifier,
          text: cleanText,
          images: extractedImgs,
          isCorrect: a.isCorrect,
        };
      });
      setAlternatives(parsedAlts);

      const correctIdx = qAlts.findIndex(
        (a) => a.id === question.correctAlternativeId || a.isCorrect
      );
      setCorrectAltIndex(correctIdx >= 0 ? correctIdx : 0);

      loadOptions();
      setErrorMessage(null);
    }
  }, [open, question]);

  useEffect(() => {
    if (areaId) {
      getSubjectsByArea(Number(areaId))
        .then(setSubjects)
        .catch(console.error);
    } else {
      setSubjects([]);
      setSubjectId('');
    }
  }, [areaId]);

  const loadOptions = async () => {
    try {
      const promises: [Promise<Origin[]>, Promise<Area[]>, Promise<Test[]>] = [
        getOrigins(),
        getAreas(),
        isAdmin
          ? getTests()
          : user?.id
          ? getTests({ createdByUserId: user.id })
          : Promise.resolve([]),
      ];
      const [oList, aList, tList] = await Promise.all(promises);
      setOrigins(oList);
      setAreas(aList);
      setTests(tList);
    } catch (err) {
      console.error('Erro ao carregar opções:', err);
    }
  };

  const handleAreaChange = (newAreaId: number | '') => {
    setAreaId(newAreaId);
  };

  const handleSubmit = async () => {
    if (!question) return;
    if (!enunciado.trim() || !areaId || !year) {
      setErrorMessage('Preencha os campos obrigatórios: Enunciado, Ano e Área.');
      return;
    }

    const validAlts = alternatives.filter(
      (a) => a.text.trim().length > 0 || (a.images && a.images.length > 0)
    );
    if (validAlts.length < 2) {
      setErrorMessage('A questão deve conter no mínimo 2 alternativas com texto ou imagem.');
      return;
    }

    setLoading(true);
    setErrorMessage(null);
    try {
      const formattedAlternatives = serializeAlternativesForApi(
        alternatives,
        isAnnulled,
        correctAltIndex
      );

      const updated = await updateQuestion(question.id, {
        enunciado: enunciado.trim(),
        identifier: identifier.trim() || undefined,
        questionType: question.questionType,
        year: Number(year),
        originId: originId ? Number(originId) : undefined,
        areaId: Number(areaId),
        subjectId: subjectId ? Number(subjectId) : undefined,
        testId: testId ? Number(testId) : undefined,
        textualReferenceId: textualReferenceId ? Number(textualReferenceId) : null,
        isPublic,
        images,
        alternatives: formattedAlternatives,
      });

      notifySuccess('Questão atualizada com sucesso!');
      if (onUpdated) onUpdated(updated);
      onClose();
    } catch (err: any) {
      console.error(err);
      setErrorMessage(err.response?.data?.message || 'Erro ao atualizar questão.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <Dialog open={open} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle sx={{ fontWeight: 800 }}>Editar Questão</DialogTitle>
      <DialogContent dividers>
        <QuestionFormFields
          identifier={identifier}
          onIdentifierChange={setIdentifier}
          enunciado={enunciado}
          onEnunciadoChange={setEnunciado}
          images={images}
          onImagesChange={setImages}
          alternatives={alternatives}
          onAlternativesChange={setAlternatives}
          correctAltIndex={correctAltIndex}
          onCorrectAltIndexChange={setCorrectAltIndex}
          isAnnulled={isAnnulled}
          onIsAnnulledChange={setIsAnnulled}
          showAnnulledSwitch={true}
          showMetadata={true}
          metadata={{
            year,
            onYearChange: setYear,
            originId,
            onOriginChange: setOriginId,
            origins,
            areaId,
            onAreaChange: handleAreaChange,
            areas,
            subjectId,
            onSubjectChange: setSubjectId,
            subjects,
            testId,
            onTestChange: setTestId,
            tests,
            isPublic,
            onIsPublicChange: setIsPublic,
            isAdmin,
          }}
        />
      </DialogContent>
      <DialogActions sx={{ p: 2 }}>
        <Button onClick={onClose} sx={{ color: 'text.secondary' }}>
          Cancelar
        </Button>
        <Button
          variant="contained"
          onClick={handleSubmit}
          disabled={loading}
          sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
        >
          {loading ? 'Salvando...' : 'Salvar Alterações'}
        </Button>
      </DialogActions>
    </Dialog>
  );
};
