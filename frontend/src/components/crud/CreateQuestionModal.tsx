import React, { useEffect, useState } from 'react';
import {
  Dialog,
  DialogTitle,
  DialogContent,
  DialogActions,
  Button,
} from '@mui/material';
import { Area, Origin, Subject, Test } from '../../types';
import {
  createQuestion,
  getAreas,
  getOrigins,
  getSubjectsByArea,
  getTests,
} from '../../services/api';
import { PALETTE_COLORS } from '../../theme/theme';
import { useAuth } from '../../context/AuthContext';
import { QuestionFormFields } from './QuestionFormFields';
import {
  FormAlternative,
  serializeAlternativesForApi,
} from '../../utils/questionFormUtils';

export interface CreateQuestionModalProps {
  open: boolean;
  onClose: () => void;
  onCreated?: () => void;
  defaultTestId?: number;
  defaultYear?: number;
  defaultAreaId?: number;
  defaultOriginId?: number;
  defaultSubjectId?: number;
}

export const CreateQuestionModal: React.FC<CreateQuestionModalProps> = ({
  open,
  onClose,
  onCreated,
  defaultTestId,
  defaultYear,
  defaultAreaId,
  defaultOriginId,
  defaultSubjectId,
}) => {
  const { user, isAdmin } = useAuth();

  const [enunciado, setEnunciado] = useState('');
  const [identifier, setIdentifier] = useState('');
  const [year, setYear] = useState<number | ''>(defaultYear || new Date().getFullYear());
  const [originId, setOriginId] = useState<number | ''>(defaultOriginId || '');
  const [areaId, setAreaId] = useState<number | ''>(defaultAreaId || '');
  const [subjectId, setSubjectId] = useState<number | ''>(defaultSubjectId || '');
  const [testId, setTestId] = useState<number | ''>(defaultTestId || '');
  const [isPublic, setIsPublic] = useState<boolean>(true);

  // Imagens do enunciado
  const [images, setImages] = useState<string[]>([]);

  // Alternativas
  const [alternatives, setAlternatives] = useState<FormAlternative[]>([
    { identifier: 'A', text: '', images: [], isCorrect: false },
    { identifier: 'B', text: '', images: [], isCorrect: false },
    { identifier: 'C', text: '', images: [], isCorrect: false },
    { identifier: 'D', text: '', images: [], isCorrect: false },
    { identifier: 'E', text: '', images: [], isCorrect: false },
  ]);
  const [correctAltIndex, setCorrectAltIndex] = useState<number>(0);
  const [isAnnulled, setIsAnnulled] = useState<boolean>(false);

  const [origins, setOrigins] = useState<Origin[]>([]);
  const [areas, setAreas] = useState<Area[]>([]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [tests, setTests] = useState<Test[]>([]);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (open) {
      loadOptions();
      if (defaultTestId) setTestId(defaultTestId);
      if (defaultYear) setYear(defaultYear);
      if (defaultAreaId) {
        setAreaId(defaultAreaId);
        getSubjectsByArea(defaultAreaId)
          .then(setSubjects)
          .catch(console.error);
      }
      if (defaultOriginId) setOriginId(defaultOriginId);
      if (defaultSubjectId) setSubjectId(defaultSubjectId);
    }
  }, [open, isAdmin, user?.id, defaultTestId, defaultYear, defaultAreaId, defaultOriginId, defaultSubjectId]);

  const loadOptions = async () => {
    try {
      const promises: [Promise<Origin[]>, Promise<Area[]>, Promise<Test[]>] = [
        isAdmin ? getOrigins() : Promise.resolve([]),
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

  const handleAreaChange = async (newAreaId: number | '') => {
    setAreaId(newAreaId);
    setSubjectId('');
    if (newAreaId) {
      try {
        const sList = await getSubjectsByArea(Number(newAreaId));
        setSubjects(sList);
      } catch (err) {
        console.error('Erro ao carregar matérias:', err);
      }
    } else {
      setSubjects([]);
    }
  };

  const resetForm = () => {
    setEnunciado('');
    setIdentifier('');
    setOriginId(defaultOriginId || '');
    setAreaId(defaultAreaId || '');
    setSubjectId(defaultSubjectId || '');
    setTestId(defaultTestId || '');
    setYear(defaultYear || new Date().getFullYear());
    setImages([]);
    setAlternatives([
      { identifier: 'A', text: '', images: [], isCorrect: false },
      { identifier: 'B', text: '', images: [], isCorrect: false },
      { identifier: 'C', text: '', images: [], isCorrect: false },
      { identifier: 'D', text: '', images: [], isCorrect: false },
      { identifier: 'E', text: '', images: [], isCorrect: false },
    ]);
    setCorrectAltIndex(0);
    setIsPublic(true);
    setIsAnnulled(false);
  };

  const handleSubmit = async () => {
    if (!enunciado.trim() || !year || !areaId) return;

    const validAlts = alternatives.filter(
      (a) => a.text.trim().length > 0 || (a.images && a.images.length > 0)
    );
    if (validAlts.length < 2) {
      alert('Informe pelo menos 2 alternativas preenchidas com texto ou imagem!');
      return;
    }

    setLoading(true);
    try {
      const finalAlternatives = serializeAlternativesForApi(
        alternatives,
        isAnnulled,
        correctAltIndex
      );

      await createQuestion({
        enunciado: enunciado.trim(),
        identifier: identifier.trim() || `Q-${Date.now().toString().slice(-4)}`,
        year: Number(year),
        originId: isAdmin && originId ? Number(originId) : undefined,
        areaId: Number(areaId),
        subjectId: subjectId ? Number(subjectId) : undefined,
        testId: testId ? Number(testId) : undefined,
        isPublic,
        images: images.length > 0 ? images : undefined,
        alternatives: finalAlternatives,
      });

      resetForm();
      onClose();
      if (onCreated) onCreated();
    } catch (err) {
      console.error('Erro ao criar questão:', err);
    } finally {
      setLoading(false);
    }
  };

  const validAlternativesCount = alternatives.filter(
    (a) => a.text.trim().length > 0 || (a.images && a.images.length > 0)
  ).length;

  const isFormValid =
    enunciado.trim().length > 0 &&
    Boolean(year) &&
    Boolean(areaId) &&
    validAlternativesCount >= 2;

  return (
    <Dialog open={open} onClose={onClose} maxWidth="md" fullWidth>
      <DialogTitle sx={{ fontWeight: 800 }}>Cadastrar Nova Questão</DialogTitle>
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
          disabled={!isFormValid || loading}
          sx={{ fontWeight: 700, backgroundColor: PALETTE_COLORS.primary }}
        >
          {loading ? 'Cadastrando...' : 'Cadastrar Questão'}
        </Button>
      </DialogActions>
    </Dialog>
  );
};
